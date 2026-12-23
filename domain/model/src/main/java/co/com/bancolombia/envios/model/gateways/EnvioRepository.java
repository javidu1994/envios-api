package co.com.bancolombia.envios.model.gateways;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

public interface EnvioRepository {

    Mono<Envio> buscar(String guia);

    Flux<CambioEstado> historial(String guia);

    /**
     * Guarda en una sola transaccion el nuevo estado, su fila de historial y el evento del outbox.
     *
     * @param previo estado que se espera tener hoy (null si el envio aun no existe); protege de carreras
     * @return false si otro proceso ya registro el cambio (duplicado o concurrencia); no se guarda nada
     */
    Mono<Boolean> registrar(CambioEstado cambio, EstadoEnvio previo, UUID eventId);

    Mono<Set<String>> bloqueados(Collection<String> guias);

    Mono<Void> bloquear(Collection<String> guias);

    Mono<Void> desbloquear(String guia);
}
