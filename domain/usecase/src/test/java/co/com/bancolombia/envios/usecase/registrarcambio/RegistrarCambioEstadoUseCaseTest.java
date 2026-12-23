package co.com.bancolombia.envios.usecase.registrarcambio;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.exception.CambioDuplicadoException;
import co.com.bancolombia.envios.model.exception.DatosInvalidosException;
import co.com.bancolombia.envios.model.exception.TransicionInvalidaException;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistrarCambioEstadoUseCaseTest {

    private static final Instant AHORA = Instant.parse("2026-01-10T10:00:00Z");

    @Mock
    private EnvioRepository envios;
    private RegistrarCambioEstadoUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new RegistrarCambioEstadoUseCase(envios);
    }

    private static Envio envioEn(EstadoEnvio estado) {
        return new Envio("G1", estado, AHORA, null, false);
    }

    @Test
    void registraRecogidoParaEnvioNuevo() {
        CambioEstado cambio = new CambioEstado("G1", EstadoEnvio.RECOGIDO, AHORA);
        when(envios.buscar("G1")).thenReturn(Mono.empty());
        when(envios.registrar(eq(cambio), eq(null), any())).thenReturn(Mono.just(true));

        StepVerifier.create(useCase.ejecutar(cambio)).expectNext(cambio).verifyComplete();
    }

    @Test
    void registraSiguienteEstado() {
        CambioEstado cambio = new CambioEstado("G1", EstadoEnvio.EN_SEDE, AHORA);
        when(envios.buscar("G1")).thenReturn(Mono.just(envioEn(EstadoEnvio.RECOGIDO)));
        when(envios.registrar(eq(cambio), eq(EstadoEnvio.RECOGIDO), any())).thenReturn(Mono.just(true));

        StepVerifier.create(useCase.ejecutar(cambio)).expectNext(cambio).verifyComplete();
    }

    @Test
    void rechazaEnvioNuevoQueNoEmpiezaEnRecogido() {
        when(envios.buscar("G1")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(new CambioEstado("G1", EstadoEnvio.EN_CAMINO, AHORA)))
                .expectError(TransicionInvalidaException.class).verify();
        verify(envios, never()).registrar(any(), any(), any());
    }

    @Test
    void rechazaSaltarEstados() {
        when(envios.buscar("G1")).thenReturn(Mono.just(envioEn(EstadoEnvio.RECOGIDO)));

        StepVerifier.create(useCase.ejecutar(new CambioEstado("G1", EstadoEnvio.ENTREGADO, AHORA)))
                .expectError(TransicionInvalidaException.class).verify();
    }

    @Test
    void estadoRepetidoEsDuplicadoYNoSeGuarda() {
        when(envios.buscar("G1")).thenReturn(Mono.just(envioEn(EstadoEnvio.EN_SEDE)));

        StepVerifier.create(useCase.ejecutar(new CambioEstado("G1", EstadoEnvio.EN_SEDE, AHORA)))
                .expectError(CambioDuplicadoException.class).verify();
        StepVerifier.create(useCase.ejecutar(new CambioEstado("G1", EstadoEnvio.RECOGIDO, AHORA)))
                .expectError(CambioDuplicadoException.class).verify();
        verify(envios, never()).registrar(any(), any(), any());
    }

    @Test
    void concurrenciaPerdidaSeReportaComoDuplicado() {
        CambioEstado cambio = new CambioEstado("G1", EstadoEnvio.EN_SEDE, AHORA);
        when(envios.buscar("G1")).thenReturn(Mono.just(envioEn(EstadoEnvio.RECOGIDO)));
        when(envios.registrar(eq(cambio), eq(EstadoEnvio.RECOGIDO), any())).thenReturn(Mono.just(false));

        StepVerifier.create(useCase.ejecutar(cambio)).expectError(CambioDuplicadoException.class).verify();
    }

    @Test
    void validaDatosObligatorios() {
        StepVerifier.create(useCase.ejecutar(new CambioEstado(" ", EstadoEnvio.RECOGIDO, AHORA)))
                .expectError(DatosInvalidosException.class).verify();
        StepVerifier.create(useCase.ejecutar(new CambioEstado("G1", null, AHORA)))
                .expectError(DatosInvalidosException.class).verify();
        StepVerifier.create(useCase.ejecutar(new CambioEstado("G1", EstadoEnvio.RECOGIDO, null)))
                .expectError(DatosInvalidosException.class).verify();
    }
}
