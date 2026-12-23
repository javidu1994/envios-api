package co.com.bancolombia.envios.usecase.consultarenvio;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.exception.EnvioNoEncontradoException;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RequiredArgsConstructor
public class ConsultarEnvioUseCase {

    private final EnvioRepository envios;

    public Mono<Envio> estadoActual(String guia) {
        return envios.buscar(guia).switchIfEmpty(Mono.error(() -> new EnvioNoEncontradoException(guia)));
    }

    /** Historial en orden cronologico; falla con 404 si la guia no existe. */
    public Flux<CambioEstado> historial(String guia) {
        return estadoActual(guia).thenMany(Flux.defer(() -> envios.historial(guia)));
    }
}
