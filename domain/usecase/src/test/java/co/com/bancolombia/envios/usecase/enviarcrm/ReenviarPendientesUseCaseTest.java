package co.com.bancolombia.envios.usecase.enviarcrm;

import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.exception.EnvioNoEncontradoException;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReenviarPendientesUseCaseTest {

    @Mock
    private EnvioRepository envios;
    @Mock
    private OutboxRepository outbox;
    @Mock
    private EnviarCambiosCrmUseCase enviar;
    @InjectMocks
    private ReenviarPendientesUseCase useCase;

    @Test
    void desbloqueaYReenviaLosPendientesEnOrden() {
        EventoEnvio e1 = new EventoEnvio(1, UUID.randomUUID(), "G1", EstadoEnvio.EN_SEDE, Instant.now());
        EventoEnvio e2 = new EventoEnvio(2, UUID.randomUUID(), "G1", EstadoEnvio.EN_DESPACHO, Instant.now());
        when(envios.buscar("G1")).thenReturn(Mono.just(new Envio("G1", EstadoEnvio.EN_DESPACHO, Instant.now(), null, true)));
        when(envios.desbloquear("G1")).thenReturn(Mono.empty());
        when(outbox.pendientesReenvio("G1")).thenReturn(Flux.just(e1, e2));
        when(enviar.ejecutar(List.of(e1, e2))).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar("G1")).expectNext(2).verifyComplete();
    }

    @Test
    void guiaInexistente() {
        when(envios.buscar("X")).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar("X")).expectError(EnvioNoEncontradoException.class).verify();
        verify(envios, never()).desbloquear("X");
    }
}
