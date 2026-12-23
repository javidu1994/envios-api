package co.com.bancolombia.envios.api.mockcrm;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * CRM SIMULADO (solo perfil "local"). Imita el contrato del CRM real: acepta hasta 200 cambios por llamada y responde
 * el encabezado x-sello-guayacan. Permite simular una caida para ver reintentos y DLQ.
 */
@Profile("local")
@RestController
@RequestMapping("/mock-crm")
public class MockCrmController {

    public static final int MAX_REGISTROS = 200;

    private final AtomicBoolean caido = new AtomicBoolean(false);
    private final AtomicLong llamadas = new AtomicLong();
    private final AtomicLong recibidos = new AtomicLong();
    private final AtomicLong repetidos = new AtomicLong();
    private final Set<String> eventIdsVistos = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final List<String> ultimos = java.util.Collections.synchronizedList(new ArrayList<>());

    public record Cambio(String eventId, String guia, String estado, String fechaHora) {
    }

    public record Lote(List<Cambio> cambios) {
    }

    @PostMapping("/estados")
    public ResponseEntity<Map<String, Object>> recibir(@RequestBody Lote lote) {
        llamadas.incrementAndGet();
        if (caido.get()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "CRM simulado caido"));
        }
        if (lote == null || lote.cambios() == null || lote.cambios().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "lote vacio"));
        }
        if (lote.cambios().size() > MAX_REGISTROS) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(Map.of("error", "maximo " + MAX_REGISTROS + " registros por llamada"));
        }
        for (Cambio c : lote.cambios()) {
            recibidos.incrementAndGet();
            if (!eventIdsVistos.add(c.eventId())) {
                repetidos.incrementAndGet();
            }
            ultimos.add(c.guia() + " -> " + c.estado());
            if (ultimos.size() > 200) {
                ultimos.remove(0);
            }
        }
        return ResponseEntity.ok()
                .header("x-sello-guayacan", "sello-" + UUID.randomUUID())
                .body(Map.of("recibidos", lote.cambios().size()));
    }

    /** Simula una caida: modo "caido" responde 503; modo "ok" vuelve a la normalidad. */
    @PostMapping("/modo/{modo}")
    public Map<String, Object> modo(@PathVariable("modo") String modo) {
        caido.set("caido".equalsIgnoreCase(modo));
        return Map.of("caido", caido.get());
    }

    @GetMapping("/estadisticas")
    public Map<String, Object> estadisticas() {
        return Map.of("caido", caido.get(), "llamadas", llamadas.get(), "cambiosRecibidos", recibidos.get(),
                "eventosUnicos", eventIdsVistos.size(), "reenviosRepetidos", repetidos.get(),
                "ultimos", List.copyOf(ultimos));
    }
}
