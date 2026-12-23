package co.com.bancolombia.envios.integration;

import co.com.bancolombia.envios.MainApplication;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.gateways.EventosGateway;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import co.com.bancolombia.envios.usecase.enviarcrm.EnviarCambiosCrmUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Prueba de integracion de punta a punta con PostgreSQL real (Testcontainers) y el CRM simulado por HTTP real.
 * Kafka se reemplaza por un doble en memoria: lo que se prueba es la API, la base de datos, el outbox, los reintentos,
 * la DLQ, el bloqueo por orden y la idempotencia frente al CRM.
 */
@Testcontainers
@Import(EnviosApiIntegrationTest.KafkaFalso.class)
@SpringBootTest(classes = MainApplication.class, webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {
                "spring.profiles.active=local",
                "kafka.consumer-enabled=false",
                "app.jobs.enabled=false",
                "app.crm.max-reintentos=2",
                "app.crm.espera-inicial=20ms"
        })
class EnviosApiIntegrationTest {

    private static final int PUERTO = puertoLibre();

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("spring.r2dbc.url", () -> "r2dbc:postgresql://%s:%d/%s".formatted(
                POSTGRES.getHost(), POSTGRES.getFirstMappedPort(), POSTGRES.getDatabaseName()));
        registro.add("spring.r2dbc.username", POSTGRES::getUsername);
        registro.add("spring.r2dbc.password", POSTGRES::getPassword);
        registro.add("server.port", () -> PUERTO);
        registro.add("adapters.crm.base-url", () -> "http://localhost:" + PUERTO);
    }

    /** Doble de Kafka: guarda lo que iria a la DLQ. */
    @TestConfiguration
    static class KafkaFalso {
        static final List<String> DLQ = new CopyOnWriteArrayList<>();

        @Bean
        @Primary
        EventosGateway eventosFalso() {
            return new EventosGateway() {
                @Override
                public Mono<Void> publicar(EventoEnvio evento) {
                    return Mono.empty();
                }

                @Override
                public Mono<Void> publicarEnDlq(EventoEnvio evento, String motivo) {
                    DLQ.add(evento.guia());
                    return Mono.empty();
                }
            };
        }
    }

    private final WebClient http = WebClient.create("http://localhost:" + PUERTO);

    @Autowired
    private DatabaseClient db;
    @Autowired
    private OutboxRepository outbox;
    @Autowired
    private EnviarCambiosCrmUseCase enviarCambios;

    // ---------- API REST ----------

    @Test
    void registraLosSeisEstadosYConsultaEstadoEHistorialEnOrden() {
        String guia = "G-API-1";
        String[] estados = {"Recogido", "En sede", "En despacho", "Pendiente envio", "En camino", "Entregado"};
        for (int i = 0; i < estados.length; i++) {
            assertEquals(201, post(guia, estados[i], "2026-01-10T1" + i + ":00:00Z"), estados[i]);
        }

        Map<?, ?> envio = get("/api/envios/" + guia, Map.class);
        assertEquals("ENTREGADO", envio.get("estadoActual"));

        List<?> historial = get("/api/envios/" + guia + "/historial", List.class);
        assertEquals(6, historial.size());
        assertEquals("RECOGIDO", ((Map<?, ?>) historial.get(0)).get("estado"));
        assertEquals("ENTREGADO", ((Map<?, ?>) historial.get(5)).get("estado"));

        assertEquals(6L, contar("SELECT count(*) FROM outbox WHERE guia = :g", guia), "un evento de outbox por cambio");
    }

    @Test
    void unCambioRepetidoSeRechazaConConflictoYNoSeDuplica() {
        String guia = "G-DUP-1";
        assertEquals(201, post(guia, "Recogido", "2026-01-10T10:00:00Z"));
        assertEquals(409, post(guia, "Recogido", "2026-01-10T10:00:00Z"));

        assertEquals(1L, contar("SELECT count(*) FROM historial_estado WHERE guia = :g", guia));
        assertEquals(1L, contar("SELECT count(*) FROM outbox WHERE guia = :g", guia));
    }

    @Test
    void variasSolicitudesSimultaneasDelMismoCambioGuardanSoloUna() {
        String guia = "G-RACE-1";
        List<Integer> estados = Flux.range(0, 8)
                .flatMap(i -> Mono.fromCallable(() -> post(guia, "Recogido", "2026-01-10T10:00:00Z"))
                        .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic()))
                .collectList().block();

        assertEquals(1, estados.stream().filter(s -> s == 201).count());
        assertEquals(7, estados.stream().filter(s -> s == 409).count());
        assertEquals(1L, contar("SELECT count(*) FROM outbox WHERE guia = :g", guia));
    }

    @Test
    void devuelveErroresClarosParaSolicitudesInvalidas() {
        assertEquals(404, status("/api/envios/NO-EXISTE"));
        assertEquals(404, status("/api/envios/NO-EXISTE/historial"));
        assertEquals(422, post("G-ERR-1", "En camino", "2026-01-10T10:00:00Z"), "un envio nuevo debe iniciar en Recogido");
        assertEquals(400, post("G-ERR-1", "Volando", "2026-01-10T10:00:00Z"));
        assertEquals(400, post("G-ERR-1", "Recogido", null), "la fecha es obligatoria");

        assertEquals(201, post("G-ERR-2", "Recogido", "2026-01-10T10:00:00Z"));
        assertEquals(422, post("G-ERR-2", "Entregado", "2026-01-10T11:00:00Z"), "no se pueden saltar estados");
    }

    // ---------- Integracion con el CRM (simulado) ----------

    @Test
    void envioAlCrmGuardaElSelloYNoReenviaLoYaConfirmado() {
        String guia = "G-CRM-1";
        post(guia, "Recogido", "2026-01-10T10:00:00Z");
        post(guia, "En sede", "2026-01-10T11:00:00Z");
        post(guia, "En despacho", "2026-01-10T12:00:00Z");
        List<EventoEnvio> eventos = eventosPendientesDe(guia);
        assertEquals(3, eventos.size());
        long antes = estadisticasCrm("cambiosRecibidos");

        enviarCambios.ejecutar(eventos).block();
        enviarCambios.ejecutar(eventos).block(); // la misma entrega otra vez (p. ej. Kafka reentrega)

        assertEquals(3, estadisticasCrm("cambiosRecibidos") - antes, "el CRM recibe cada cambio una sola vez");
        Map<?, ?> envio = get("/api/envios/" + guia, Map.class);
        assertNotNull(envio.get("selloCrm"), "se guarda el x-sello-guayacan");
        assertTrue(envio.get("selloCrm").toString().startsWith("sello-"));
        assertEquals(3L, contar("SELECT count(*) FROM outbox WHERE guia = :g AND estado_crm = 'CONFIRMADO'", guia));
    }

    @Test
    void siElCrmCaeVaALaDlqBloqueaElEnvioYLaApiSigueOperandoHastaElReenvio() {
        String guia = "G-CRM-2";
        post(guia, "Recogido", "2026-01-10T10:00:00Z");
        List<EventoEnvio> primero = eventosPendientesDe(guia);

        modoCrm("caido");
        try {
            enviarCambios.ejecutar(primero).block(); // agota reintentos -> DLQ
            assertEquals(1, KafkaFalso.DLQ.stream().filter(guia::equals).count());
            assertEquals(Boolean.TRUE, get("/api/envios/" + guia, Map.class).get("bloqueado"));
            assertEquals(1L, contar("SELECT count(*) FROM outbox WHERE guia = :g AND estado_crm = 'FALLIDO'", guia));

            // La API sigue aceptando cambios aunque el CRM este caido
            assertEquals(201, post(guia, "En sede", "2026-01-10T11:00:00Z"));
            List<EventoEnvio> segundo = new ArrayList<>(eventosPendientesDe(guia));
            segundo.removeIf(e -> e.eventId().equals(primero.get(0).eventId()));
            enviarCambios.ejecutar(segundo).block(); // retenido: no se envia mientras el envio este bloqueado
            assertEquals(1L, contar("SELECT count(*) FROM outbox WHERE guia = :g AND estado_crm = 'RETENIDO'", guia));
        } finally {
            modoCrm("ok");
        }

        long antes = estadisticasCrm("cambiosRecibidos");
        Map<?, ?> respuesta = http.post().uri("/api/operaciones/envios/" + guia + "/reenvio")
                .retrieve().bodyToMono(Map.class).block();

        assertEquals(2, respuesta.get("reenviados"));
        assertEquals(2, estadisticasCrm("cambiosRecibidos") - antes, "se reenvian en orden los dos cambios");
        Map<?, ?> envio = get("/api/envios/" + guia, Map.class);
        assertEquals(Boolean.FALSE, envio.get("bloqueado"));
        assertNotNull(envio.get("selloCrm"));
        assertEquals(2L, contar("SELECT count(*) FROM outbox WHERE guia = :g AND estado_crm = 'CONFIRMADO'", guia));
    }

    // ---------- utilidades ----------

    private int post(String guia, String estado, String fechaHora) {
        Map<String, Object> cuerpo = new java.util.HashMap<>();
        cuerpo.put("estado", estado);
        if (fechaHora != null) {
            cuerpo.put("fechaHora", fechaHora);
        }
        return http.post().uri("/api/envios/{guia}/estados", guia).bodyValue(cuerpo)
                .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())).block();
    }

    private int status(String uri) {
        return http.get().uri(uri).exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())).block();
    }

    private <T> T get(String uri, Class<T> tipo) {
        return http.get().uri(uri).retrieve().bodyToMono(tipo).block();
    }

    private void modoCrm(String modo) {
        http.post().uri("/mock-crm/modo/" + modo).retrieve().toBodilessEntity().block();
    }

    private long estadisticasCrm(String campo) {
        return ((Number) get("/mock-crm/estadisticas", Map.class).get(campo)).longValue();
    }

    private long contar(String sql, String guia) {
        return db.sql(sql).bind("g", guia).map((row, md) -> row.get(0, Long.class)).one().block();
    }

    private List<EventoEnvio> eventosPendientesDe(String guia) {
        return outbox.pendientesPublicacion(10_000).filter(e -> e.guia().equals(guia)).collectList().block();
    }

    private static int puertoLibre() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
