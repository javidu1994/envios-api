package co.com.bancolombia.envios.usecase.publicaroutbox;

import co.com.bancolombia.envios.model.gateways.EventosGateway;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/**
 * Publica los eventos pendientes del outbox en orden. Publica uno a uno y se detiene en el primer fallo para no
 * alterar el orden; lo no publicado se reintenta en la siguiente corrida.
 */
@RequiredArgsConstructor
public class PublicarOutboxUseCase {

    private final OutboxRepository outbox;
    private final EventosGateway eventos;

    /** @return cantidad de eventos publicados en esta corrida */
    public Mono<Long> ejecutar(int limite) {
        return outbox.pendientesPublicacion(limite)
                .concatMap(evento -> eventos.publicar(evento)
                        .then(Mono.defer(() -> outbox.marcarPublicado(evento.secuencia())))
                        .thenReturn(evento))
                .count();
    }
}
