package co.com.bancolombia.envios.api;

import co.com.bancolombia.envios.api.dto.CambioEstadoRequest;
import co.com.bancolombia.envios.api.dto.CambioEstadoResponse;
import co.com.bancolombia.envios.api.dto.EnvioResponse;
import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.exception.DatosInvalidosException;
import co.com.bancolombia.envios.usecase.consultarenvio.ConsultarEnvioUseCase;
import co.com.bancolombia.envios.usecase.registrarcambio.RegistrarCambioEstadoUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/envios")
@RequiredArgsConstructor
public class EnviosController {

    private final RegistrarCambioEstadoUseCase registrar;
    private final ConsultarEnvioUseCase consultar;

    @PostMapping("/{guia}/estados")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<CambioEstadoResponse> registrarCambio(@PathVariable("guia") String guia,
                                                      @RequestBody Mono<CambioEstadoRequest> cuerpo) {
        return cuerpo
                .switchIfEmpty(Mono.error(new DatosInvalidosException("El cuerpo de la solicitud es obligatorio")))
                .flatMap(r -> registrar.ejecutar(new CambioEstado(guia, EstadoEnvio.desde(r.estado()), r.fechaHora())))
                .map(CambioEstadoResponse::desde);
    }

    @GetMapping("/{guia}")
    public Mono<EnvioResponse> estadoActual(@PathVariable("guia") String guia) {
        return consultar.estadoActual(guia).map(EnvioResponse::desde);
    }

    @GetMapping("/{guia}/historial")
    public Flux<CambioEstadoResponse> historial(@PathVariable("guia") String guia) {
        return consultar.historial(guia).map(CambioEstadoResponse::desde);
    }
}
