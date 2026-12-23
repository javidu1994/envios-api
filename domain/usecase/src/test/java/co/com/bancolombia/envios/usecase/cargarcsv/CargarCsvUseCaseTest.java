package co.com.bancolombia.envios.usecase.cargarcsv;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.envio.PoliticaCargaCsv;
import co.com.bancolombia.envios.model.exception.CambioDuplicadoException;
import co.com.bancolombia.envios.model.exception.TransicionInvalidaException;
import co.com.bancolombia.envios.model.gateways.ArchivoGateway;
import co.com.bancolombia.envios.usecase.registrarcambio.RegistrarCambioEstadoUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CargarCsvUseCaseTest {

    @Mock
    private ArchivoGateway archivos;
    private RegistrarCambioEstadoUseCase registrar;
    private CargarCsvUseCase useCase;

    @BeforeEach
    void setUp() {
        registrar = mock(RegistrarCambioEstadoUseCase.class);
        useCase = new CargarCsvUseCase(archivos, registrar, new PoliticaCargaCsv(2));
    }

    @Test
    void cargaFilasValidasYSeparaDuplicadasYRechazadas() {
        when(archivos.leerLineas("entrada/a.csv")).thenReturn(Flux.just(
                "guia,estado,fechaHora",
                "G1,Recogido,2026-01-10T10:00:00Z",
                "G1,Recogido,2026-01-10T10:00:00Z",      // duplicada
                "G2,Volando,2026-01-10T10:00:00Z",       // estado invalido
                "G3,Recogido,no-es-fecha",               // fecha invalida
                "",                                      // vacia: se ignora
                "G4,Entregado,2026-01-10T10:00:00Z",     // transicion invalida
                "solo-una-columna"));
        AtomicInteger llamadasG1 = new AtomicInteger();
        when(registrar.ejecutar(any())).thenAnswer(inv -> {
            CambioEstado c = inv.getArgument(0);
            if (c.guia().equals("G4")) {
                return Mono.error(new TransicionInvalidaException("debe iniciar en Recogido"));
            }
            return llamadasG1.incrementAndGet() == 1
                    ? Mono.just(c)
                    : Mono.error(new CambioDuplicadoException("ya existe"));
        });
        when(archivos.marcarProcesado("entrada/a.csv")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.procesar("entrada/a.csv"))
                .assertNext(r -> {
                    assertEquals(6, r.filasLeidas());
                    assertEquals(1, r.cargadas());
                    assertEquals(1, r.duplicadas());
                    assertEquals(4, r.rechazadas());
                    assertEquals(4, r.muestraRechazadas().size());
                    assertTrue(r.archivoValido());
                })
                .verifyComplete();

        verify(archivos).marcarProcesado("entrada/a.csv");
    }

    @Test
    void rechazaElArchivoSiElEncabezadoEsInvalido() {
        when(archivos.leerLineas("entrada/mal.csv")).thenReturn(Flux.just("nombre,valor", "G1,Recogido,2026-01-10T10:00:00Z"));
        when(archivos.marcarRechazado("entrada/mal.csv")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.procesar("entrada/mal.csv"))
                .assertNext(r -> {
                    assertFalse(r.archivoValido());
                    assertEquals(0, r.cargadas());
                })
                .verifyComplete();

        verify(registrar, never()).ejecutar(any());
        verify(archivos).marcarRechazado("entrada/mal.csv");
        verify(archivos, never()).marcarProcesado("entrada/mal.csv");
    }

    @Test
    void archivoVacioSeRechaza() {
        when(archivos.leerLineas("entrada/vacio.csv")).thenReturn(Flux.empty());
        when(archivos.marcarRechazado("entrada/vacio.csv")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.procesar("entrada/vacio.csv"))
                .assertNext(r -> assertFalse(r.archivoValido()))
                .verifyComplete();
    }

    @Test
    void ejecutarProcesaCadaArchivoPendiente() {
        when(archivos.listarPendientes()).thenReturn(Flux.just("entrada/1.csv", "entrada/2.csv"));
        when(archivos.leerLineas(any())).thenReturn(Flux.just("guia,estado,fechaHora"));
        when(archivos.marcarProcesado(any())).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar()).expectNextCount(2).verifyComplete();
    }
}
