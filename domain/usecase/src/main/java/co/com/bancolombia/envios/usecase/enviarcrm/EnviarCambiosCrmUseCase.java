package co.com.bancolombia.envios.usecase.enviarcrm;

import co.com.bancolombia.envios.model.envio.EstadoCrm;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.envio.PoliticaEnvioCrm;
import co.com.bancolombia.envios.model.exception.CrmNoDisponibleException;
import co.com.bancolombia.envios.model.exception.CupoDiarioAgotadoException;
import co.com.bancolombia.envios.model.gateways.CrmGateway;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import co.com.bancolombia.envios.model.gateways.EventosGateway;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.java.Log;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * Envia al CRM los eventos recibidos, en orden y por lotes.
 * <ul>
 *   <li>Duplicados: ignora lo que el CRM ya confirmo.</li>
 *   <li>Orden: los envios bloqueados (un cambio anterior agoto reintentos) quedan RETENIDOS.</li>
 *   <li>Reintentos: espera creciente solo ante CRM no disponible; al agotarse va a la DLQ y bloquea el envio.</li>
 *   <li>Cupo diario agotado: los eventos quedan RETENIDOS hasta que haya cupo (reenvio).</li>
 * </ul>
 */
@Log
@RequiredArgsConstructor
public class EnviarCambiosCrmUseCase {

    private final CrmGateway crm;
    private final OutboxRepository outbox;
    private final EnvioRepository envios;
    private final EventosGateway eventos;
    private final PoliticaEnvioCrm politica;

    public Mono<Void> ejecutar(List<EventoEnvio> recibidos) {
        return Mono.defer(() -> {
            List<EventoEnvio> ordenados = sinRepetidos(recibidos);
            if (ordenados.isEmpty()) {
                return Mono.empty();
            }
            Set<UUID> ids = ordenados.stream().map(EventoEnvio::eventId).collect(Collectors.toSet());
            return outbox.confirmados(ids)
                    .flatMapMany(confirmados -> Flux.fromIterable(lotes(ordenados.stream()
                            .filter(e -> !confirmados.contains(e.eventId())).toList())))
                    .concatMap(this::procesarLote)
                    .then();
        });
    }

    private Mono<Void> procesarLote(List<EventoEnvio> lote) {
        Set<String> guias = lote.stream().map(EventoEnvio::guia).collect(Collectors.toSet());
        return envios.bloqueados(guias).flatMap(bloqueados -> {
            List<EventoEnvio> retenidos = lote.stream().filter(e -> bloqueados.contains(e.guia())).toList();
            List<EventoEnvio> enviables = lote.stream().filter(e -> !bloqueados.contains(e.guia())).toList();
            Mono<Void> retener = retenidos.isEmpty() ? Mono.empty()
                    : outbox.marcarEstado(ids(retenidos), EstadoCrm.RETENIDO, "Envio bloqueado por un cambio fallido");
            return retener.then(enviables.isEmpty() ? Mono.<Void>empty() : enviarConReintentos(enviables));
        });
    }

    private Mono<Void> enviarConReintentos(List<EventoEnvio> lote) {
        return crm.enviar(lote)
                .retryWhen(Retry.backoff(politica.maxReintentos(), politica.esperaInicial())
                        .filter(CrmNoDisponibleException.class::isInstance)
                        .onRetryExhaustedThrow((spec, senal) -> senal.failure()))
                .flatMap(resultado -> outbox.marcarConfirmados(lote, resultado.sello()))
                .onErrorResume(CupoDiarioAgotadoException.class, e -> {
                    log.warning("Cupo diario del CRM agotado; %d cambios quedan retenidos".formatted(lote.size()));
                    return outbox.marcarEstado(ids(lote), EstadoCrm.RETENIDO, e.getMessage());
                })
                .onErrorResume(e -> e instanceof co.com.bancolombia.envios.model.exception.DomainException,
                        e -> enviarADlq(lote, e));
    }

    private Mono<Void> enviarADlq(List<EventoEnvio> lote, Throwable causa) {
        log.log(Level.SEVERE, "ALERTA: %d cambios agotaron sus reintentos y van a la DLQ: %s"
                .formatted(lote.size(), causa.getMessage()));
        Set<String> guias = lote.stream().map(EventoEnvio::guia).collect(Collectors.toSet());
        return outbox.marcarEstado(ids(lote), EstadoCrm.FALLIDO, causa.getMessage())
                .then(envios.bloquear(guias))
                .then(Flux.fromIterable(lote).concatMap(e -> eventos.publicarEnDlq(e, causa.getMessage())).then());
    }

    private List<List<EventoEnvio>> lotes(List<EventoEnvio> eventos) {
        List<List<EventoEnvio>> lotes = new ArrayList<>();
        for (int i = 0; i < eventos.size(); i += politica.maxLote()) {
            lotes.add(eventos.subList(i, Math.min(i + politica.maxLote(), eventos.size())));
        }
        return lotes;
    }

    private static List<EventoEnvio> sinRepetidos(List<EventoEnvio> recibidos) {
        Set<UUID> vistos = new HashSet<>();
        return recibidos.stream()
                .filter(e -> vistos.add(e.eventId()))
                .sorted(Comparator.comparingLong(EventoEnvio::secuencia))
                .toList();
    }

    private static List<UUID> ids(List<EventoEnvio> eventos) {
        return eventos.stream().map(EventoEnvio::eventId).toList();
    }
}
