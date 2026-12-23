package co.com.bancolombia.envios.usecase.enviarcrm;

import co.com.bancolombia.envios.model.exception.EnvioNoEncontradoException;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/** Operaciones: desbloquea un envio y reenvia en orden sus cambios retenidos o fallidos. */
@RequiredArgsConstructor
public class ReenviarPendientesUseCase {

    private final EnvioRepository envios;
    private final OutboxRepository outbox;
    private final EnviarCambiosCrmUseCase enviar;

    /** @return cantidad de cambios que se intentaron reenviar */
    public Mono<Integer> ejecutar(String guia) {
        return envios.buscar(guia)
                .switchIfEmpty(Mono.error(() -> new EnvioNoEncontradoException(guia)))
                .then(Mono.defer(() -> envios.desbloquear(guia)))
                .then(Mono.defer(() -> outbox.pendientesReenvio(guia).collectList()))
                .flatMap(pendientes -> enviar.ejecutar(pendientes).thenReturn(pendientes.size()));
    }
}
