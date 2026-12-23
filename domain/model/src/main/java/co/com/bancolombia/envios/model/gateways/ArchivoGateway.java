package co.com.bancolombia.envios.model.gateways;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ArchivoGateway {

    /** Claves de los archivos pendientes de procesar. */
    Flux<String> listarPendientes();

    /** Lee el archivo linea a linea, en streaming (sin cargarlo completo en memoria). */
    Flux<String> leerLineas(String clave);

    Mono<Void> marcarProcesado(String clave);

    Mono<Void> marcarRechazado(String clave);
}
