package co.com.bancolombia.envios.model.gateways;

import co.com.bancolombia.envios.model.envio.EstadoCrm;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

public interface OutboxRepository {

    /** Eventos aun no publicados, en orden de secuencia. */
    Flux<EventoEnvio> pendientesPublicacion(int limite);

    Mono<Void> marcarPublicado(long secuencia);

    /** De los ids dados, los que el CRM ya confirmo. */
    Mono<Set<UUID>> confirmados(Collection<UUID> eventIds);

    /** Marca los eventos como confirmados y guarda el sello en cada envio, en una transaccion. */
    Mono<Void> marcarConfirmados(Collection<EventoEnvio> eventos, String sello);

    Mono<Void> marcarEstado(Collection<UUID> eventIds, EstadoCrm estado, String detalle);

    /** Eventos retenidos o fallidos de un envio, en orden de secuencia. */
    Flux<EventoEnvio> pendientesReenvio(String guia);
}
