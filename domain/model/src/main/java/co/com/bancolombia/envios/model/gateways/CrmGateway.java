package co.com.bancolombia.envios.model.gateways;

import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.envio.ResultadoCrm;
import reactor.core.publisher.Mono;

import java.util.List;

public interface CrmGateway {

    /**
     * Envia un lote (maximo 200) en orden. Errores: CrmNoDisponibleException (reintentable),
     * CrmRechazoException y CupoDiarioAgotadoException.
     */
    Mono<ResultadoCrm> enviar(List<EventoEnvio> lote);
}
