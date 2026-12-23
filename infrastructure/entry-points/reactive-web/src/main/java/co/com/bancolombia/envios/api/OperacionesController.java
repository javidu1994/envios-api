package co.com.bancolombia.envios.api;

import co.com.bancolombia.envios.usecase.enviarcrm.ReenviarPendientesUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;

/** Flujo 3 (Operaciones): pedir el reenvio de los cambios retenidos o fallidos de un envio. */
@RestController
@RequestMapping("/api/operaciones")
@RequiredArgsConstructor
public class OperacionesController {

    private final ReenviarPendientesUseCase reenviar;

    @PostMapping("/envios/{guia}/reenvio")
    public Mono<Map<String, Object>> reenviar(@PathVariable("guia") String guia) {
        return reenviar.ejecutar(guia).map(cantidad -> Map.of("guia", guia, "reenviados", cantidad));
    }
}
