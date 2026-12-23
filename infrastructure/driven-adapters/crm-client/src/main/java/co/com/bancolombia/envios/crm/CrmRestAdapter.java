package co.com.bancolombia.envios.crm;

import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.envio.ResultadoCrm;
import co.com.bancolombia.envios.model.exception.CrmNoDisponibleException;
import co.com.bancolombia.envios.model.exception.CrmRechazoException;
import co.com.bancolombia.envios.model.exception.CupoDiarioAgotadoException;
import co.com.bancolombia.envios.model.exception.DomainException;
import co.com.bancolombia.envios.model.gateways.CrmGateway;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.List;

/** Cliente REST del CRM: envia un lote en orden y devuelve el sello del encabezado x-sello-guayacan. */
@Component
public class CrmRestAdapter implements CrmGateway {

    static final String ENCABEZADO_SELLO = "x-sello-guayacan";

    private final WebClient webClient;
    private final CrmProperties props;
    private final CupoDiario cupo;

    public CrmRestAdapter(WebClient crmWebClient, CrmProperties props) {
        this.webClient = crmWebClient;
        this.props = props;
        this.cupo = new CupoDiario(props.limiteDiario(), Clock.systemDefaultZone());
    }

    @Override
    public Mono<ResultadoCrm> enviar(List<EventoEnvio> lote) {
        return Mono.defer(() -> {
            if (!cupo.tomar()) {
                return Mono.error(new CupoDiarioAgotadoException());
            }
            return webClient.post()
                    .uri(props.path())
                    .headers(h -> {
                        if (props.token() != null && !props.token().isBlank()) {
                            h.setBearerAuth(props.token());
                        }
                    })
                    .bodyValue(new LoteRequest(lote.stream().map(CambioDto::desde).toList()))
                    .exchangeToMono(this::interpretar)
                    // Fallos de red o timeout: el CRM no esta disponible, se puede reintentar.
                    .onErrorMap(e -> !(e instanceof DomainException),
                            e -> new CrmNoDisponibleException("No se pudo contactar al CRM: " + e.getMessage(), e));
        });
    }

    private Mono<ResultadoCrm> interpretar(ClientResponse respuesta) {
        HttpStatusCode status = respuesta.statusCode();
        if (status.is2xxSuccessful()) {
            String sello = respuesta.headers().asHttpHeaders().getFirst(ENCABEZADO_SELLO);
            return respuesta.releaseBody().then(sello == null || sello.isBlank()
                    ? Mono.error(new CrmRechazoException("El CRM respondio sin el encabezado " + ENCABEZADO_SELLO))
                    : Mono.just(new ResultadoCrm(sello)));
        }
        Mono<Void> liberar = respuesta.releaseBody();
        if (status.is5xxServerError() || status.value() == 429 || status.value() == 408) {
            return liberar.then(Mono.error(new CrmNoDisponibleException("CRM respondio " + status.value(), null)));
        }
        return liberar.then(Mono.error(new CrmRechazoException("CRM rechazo el lote con " + status.value())));
    }

    record LoteRequest(List<CambioDto> cambios) {
    }

    record CambioDto(String eventId, String guia, String estado, String fechaHora) {
        static CambioDto desde(EventoEnvio e) {
            return new CambioDto(e.eventId().toString(), e.guia(), e.estado().etiqueta(), e.fechaHora().toString());
        }
    }
}
