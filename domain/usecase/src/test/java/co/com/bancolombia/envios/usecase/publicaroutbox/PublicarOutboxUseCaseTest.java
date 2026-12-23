package co.com.bancolombia.envios.usecase.publicaroutbox;

import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.gateways.EventosGateway;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicarOutboxUseCaseTest {

    @Mock
    private OutboxRepository outbox;
    @Mock
    private EventosGateway eventos;
    @InjectMocks
    private PublicarOutboxUseCase useCase;

    private static EventoEnvio evento(long secuencia, EstadoEnvio estado) {
        return new EventoEnvio(secuencia, UUID.randomUUID(), "G1", estado, Instant.now());
    }

    @Test
    void publicaEnOrdenYMarcaCadaEvento() {
        EventoEnvio e1 = evento(1, EstadoEnvio.RECOGIDO);
        EventoEnvio e2 = evento(2, EstadoEnvio.EN_SEDE);
        when(outbox.pendientesPublicacion(100)).thenReturn(Flux.just(e1, e2));
        when(eventos.publicar(e1)).thenReturn(Mono.empty());
        when(eventos.publicar(e2)).thenReturn(Mono.empty());
        when(outbox.marcarPublicado(anyLong())).thenReturn(Mono.empty());

        StepVerifier.create(useCase.ejecutar(100)).expectNext(2L).verifyComplete();

        InOrder orden = inOrder(eventos, outbox);
        orden.verify(eventos).publicar(e1);
        orden.verify(outbox).marcarPublicado(1);
        orden.verify(eventos).publicar(e2);
        orden.verify(outbox).marcarPublicado(2);
    }

    @Test
    void siFallaUnaPublicacionSeDetieneYNoMarcaNiAdelantaLosSiguientes() {
        EventoEnvio e1 = evento(1, EstadoEnvio.RECOGIDO);
        EventoEnvio e2 = evento(2, EstadoEnvio.EN_SEDE);
        when(outbox.pendientesPublicacion(100)).thenReturn(Flux.just(e1, e2));
        when(eventos.publicar(e1)).thenReturn(Mono.error(new IllegalStateException("broker caido")));

        StepVerifier.create(useCase.ejecutar(100)).expectError(IllegalStateException.class).verify();

        verify(outbox, never()).marcarPublicado(anyLong());
        verify(eventos, never()).publicar(e2);
    }
}
