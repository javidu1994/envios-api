package co.com.bancolombia.envios.usecase.consultarenvio;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.exception.EnvioNoEncontradoException;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;

import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsultarEnvioUseCaseTest {

    @Mock
    private EnvioRepository envios;
    @InjectMocks
    private ConsultarEnvioUseCase useCase;

    @Test
    void devuelveEstadoActual() {
        Envio envio = new Envio("G1", EstadoEnvio.EN_CAMINO, Instant.now(), "sello", false);
        when(envios.buscar("G1")).thenReturn(Mono.just(envio));

        StepVerifier.create(useCase.estadoActual("G1")).expectNext(envio).verifyComplete();
    }

    @Test
    void guiaInexistenteEsNoEncontrada() {
        when(envios.buscar("X")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.estadoActual("X")).expectError(EnvioNoEncontradoException.class).verify();
        StepVerifier.create(useCase.historial("X")).expectError(EnvioNoEncontradoException.class).verify();
    }

    @Test
    void devuelveHistorialEnElOrdenDelRepositorio() {
        Instant t = Instant.parse("2026-01-10T10:00:00Z");
        CambioEstado a = new CambioEstado("G1", EstadoEnvio.RECOGIDO, t);
        CambioEstado b = new CambioEstado("G1", EstadoEnvio.EN_SEDE, t.plusSeconds(60));
        when(envios.buscar("G1")).thenReturn(Mono.just(new Envio("G1", EstadoEnvio.EN_SEDE, t, null, false)));
        when(envios.historial("G1")).thenReturn(Flux.just(a, b));

        StepVerifier.create(useCase.historial("G1")).expectNext(a, b).verifyComplete();
    }
}
