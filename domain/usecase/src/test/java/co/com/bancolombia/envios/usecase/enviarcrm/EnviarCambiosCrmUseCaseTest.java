package co.com.bancolombia.envios.usecase.enviarcrm;

import co.com.bancolombia.envios.model.envio.EstadoCrm;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.envio.PoliticaEnvioCrm;
import co.com.bancolombia.envios.model.envio.ResultadoCrm;
import co.com.bancolombia.envios.model.exception.CrmNoDisponibleException;
import co.com.bancolombia.envios.model.exception.CrmRechazoException;
import co.com.bancolombia.envios.model.exception.CupoDiarioAgotadoException;
import co.com.bancolombia.envios.model.gateways.CrmGateway;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import co.com.bancolombia.envios.model.gateways.EventosGateway;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnviarCambiosCrmUseCaseTest {

    @Mock
    private CrmGateway crm;
    @Mock
    private OutboxRepository outbox;
    @Mock
    private EnvioRepository envios;
    @Mock
    private EventosGateway eventos;
    private EnviarCambiosCrmUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new EnviarCambiosCrmUseCase(crm, outbox, envios, eventos,
                new PoliticaEnvioCrm(200, 2, Duration.ofMillis(10)));
    }

    private static EventoEnvio evento(long secuencia, String guia, EstadoEnvio estado) {
        return new EventoEnvio(secuencia, UUID.randomUUID(), guia, estado, Instant.parse("2026-01-10T10:00:00Z"));
    }

    private void sinConfirmadosNiBloqueados() {
        when(outbox.confirmados(anyCollection())).thenReturn(Mono.just(Set.of()));
        when(envios.bloqueados(anyCollection())).thenReturn(Mono.just(Set.of()));
    }

    @Test
    void enviaYConfirmaGuardandoElSello() {
        EventoEnvio e1 = evento(1, "G1", EstadoEnvio.RECOGIDO);
        sinConfirmadosNiBloqueados();
        when(crm.enviar(List.of(e1))).thenReturn(Mono.just(new ResultadoCrm("sello-1")));
        when(outbox.marcarConfirmados(List.of(e1), "sello-1")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(List.of(e1))).verifyComplete();

        verify(outbox).marcarConfirmados(List.of(e1), "sello-1");
    }

    @Test
    void noReenviaLoQueElCrmYaConfirmo() {
        EventoEnvio e1 = evento(1, "G1", EstadoEnvio.RECOGIDO);
        when(outbox.confirmados(anyCollection())).thenReturn(Mono.just(Set.of(e1.eventId())));

        StepVerifier.create(useCase.ejecutar(List.of(e1, e1))).verifyComplete();

        verify(crm, never()).enviar(any());
    }

    @Test
    void ordenaPorSecuenciaYDivideEnLotesDeMaximo200() {
        List<EventoEnvio> eventosEnDesorden = IntStream.rangeClosed(1, 450).boxed()
                .sorted((a, b) -> b - a)
                .map(i -> evento(i, "G" + i, EstadoEnvio.RECOGIDO)).toList();
        sinConfirmadosNiBloqueados();
        when(crm.enviar(any())).thenReturn(Mono.just(new ResultadoCrm("s")));
        when(outbox.marcarConfirmados(anyCollection(), anyString())).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(eventosEnDesorden)).verifyComplete();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EventoEnvio>> lotes = ArgumentCaptor.forClass(List.class);
        verify(crm, times(3)).enviar(lotes.capture());
        assertEquals(List.of(200, 200, 50), lotes.getAllValues().stream().map(List::size).toList());
        assertEquals(1, lotes.getAllValues().get(0).get(0).secuencia());
        assertEquals(450, lotes.getAllValues().get(2).get(49).secuencia());
    }

    @Test
    void reintentaAnteCrmNoDisponibleYTerminaConfirmando() {
        EventoEnvio e1 = evento(1, "G1", EstadoEnvio.RECOGIDO);
        sinConfirmadosNiBloqueados();
        AtomicInteger intentos = new AtomicInteger();
        when(crm.enviar(List.of(e1))).thenReturn(Mono.defer(() -> intentos.incrementAndGet() < 3
                ? Mono.error(new CrmNoDisponibleException("503", null))
                : Mono.just(new ResultadoCrm("ok"))));
        when(outbox.marcarConfirmados(List.of(e1), "ok")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(List.of(e1))).verifyComplete();

        assertEquals(3, intentos.get());
        verify(eventos, never()).publicarEnDlq(any(), anyString());
    }

    @Test
    void alAgotarReintentosVaALaDlqYBloqueaElEnvio() {
        EventoEnvio e1 = evento(1, "G1", EstadoEnvio.RECOGIDO);
        sinConfirmadosNiBloqueados();
        AtomicInteger intentos = new AtomicInteger();
        when(crm.enviar(List.of(e1))).thenReturn(Mono.defer(() -> {
            intentos.incrementAndGet();
            return Mono.error(new CrmNoDisponibleException("CRM caido", null));
        }));
        when(outbox.marcarEstado(anyCollection(), eq(EstadoCrm.FALLIDO), anyString())).thenReturn(Mono.empty());
        when(envios.bloquear(anyCollection())).thenReturn(Mono.empty());
        when(eventos.publicarEnDlq(eq(e1), anyString())).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(List.of(e1))).verifyComplete();

        assertEquals(3, intentos.get()); // 1 intento + 2 reintentos
        verify(envios).bloquear(Set.of("G1"));
        verify(eventos).publicarEnDlq(eq(e1), anyString());
        verify(outbox, never()).marcarConfirmados(anyCollection(), anyString());
    }

    @Test
    void unRechazoDelCrmNoSeReintentaYVaALaDlq() {
        EventoEnvio e1 = evento(1, "G1", EstadoEnvio.RECOGIDO);
        sinConfirmadosNiBloqueados();
        when(crm.enviar(List.of(e1))).thenReturn(Mono.error(new CrmRechazoException("400")));
        when(outbox.marcarEstado(anyCollection(), eq(EstadoCrm.FALLIDO), anyString())).thenReturn(Mono.empty());
        when(envios.bloquear(anyCollection())).thenReturn(Mono.empty());
        when(eventos.publicarEnDlq(eq(e1), anyString())).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(List.of(e1))).verifyComplete();

        verify(crm, times(1)).enviar(any());
        verify(eventos).publicarEnDlq(eq(e1), anyString());
    }

    @Test
    void losEnviosBloqueadosQuedanRetenidosYNoSeEnvian() {
        EventoEnvio bloqueado = evento(1, "G1", EstadoEnvio.EN_SEDE);
        EventoEnvio libre = evento(2, "G2", EstadoEnvio.RECOGIDO);
        when(outbox.confirmados(anyCollection())).thenReturn(Mono.just(Set.of()));
        when(envios.bloqueados(anyCollection())).thenReturn(Mono.just(Set.of("G1")));
        when(outbox.marcarEstado(List.of(bloqueado.eventId()), EstadoCrm.RETENIDO,
                "Envio bloqueado por un cambio fallido")).thenReturn(Mono.empty());
        when(crm.enviar(List.of(libre))).thenReturn(Mono.just(new ResultadoCrm("s")));
        when(outbox.marcarConfirmados(List.of(libre), "s")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(List.of(bloqueado, libre))).verifyComplete();

        verify(crm, never()).enviar(List.of(bloqueado));
        verify(outbox).marcarEstado(List.of(bloqueado.eventId()), EstadoCrm.RETENIDO,
                "Envio bloqueado por un cambio fallido");
    }

    @Test
    void sinCupoDiarioLosCambiosQuedanRetenidosSinDlqNiBloqueo() {
        EventoEnvio e1 = evento(1, "G1", EstadoEnvio.RECOGIDO);
        sinConfirmadosNiBloqueados();
        when(crm.enviar(List.of(e1))).thenReturn(Mono.error(new CupoDiarioAgotadoException()));
        when(outbox.marcarEstado(anyCollection(), eq(EstadoCrm.RETENIDO), anyString())).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(List.of(e1))).verifyComplete();

        verify(envios, never()).bloquear(anyCollection());
        verify(eventos, never()).publicarEnDlq(any(), anyString());
    }
}
