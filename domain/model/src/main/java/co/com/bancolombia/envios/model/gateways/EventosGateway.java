package co.com.bancolombia.envios.model.gateways;

import co.com.bancolombia.envios.model.envio.EventoEnvio;
import reactor.core.publisher.Mono;

public interface EventosGateway {

    /** Publica el evento particionado por guia; completa solo cuando el broker confirma. */
    Mono<Void> publicar(EventoEnvio evento);

    /** Envia a la cola de errores un evento que agoto sus reintentos. */
    Mono<Void> publicarEnDlq(EventoEnvio evento, String motivo);
}
