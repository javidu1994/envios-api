package co.com.bancolombia.envios.r2dbc;

import co.com.bancolombia.envios.model.envio.EstadoCrm;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.gateways.OutboxRepository;
import io.r2dbc.spi.Row;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
public class OutboxR2dbcAdapter implements OutboxRepository {

    private static final String COLUMNAS = "secuencia, event_id, guia, estado, fecha_hora";

    private final DatabaseClient db;
    private final TransactionalOperator tx;

    public OutboxR2dbcAdapter(DatabaseClient db, ReactiveTransactionManager transactionManager) {
        this.db = db;
        this.tx = TransactionalOperator.create(transactionManager);
    }

    @Override
    public Flux<EventoEnvio> pendientesPublicacion(int limite) {
        return db.sql("SELECT " + COLUMNAS + " FROM outbox WHERE publicado = FALSE ORDER BY secuencia LIMIT :limite")
                .bind("limite", limite)
                .map((row, md) -> aEvento(row))
                .all();
    }

    @Override
    public Mono<Void> marcarPublicado(long secuencia) {
        return db.sql("UPDATE outbox SET publicado = TRUE WHERE secuencia = :secuencia")
                .bind("secuencia", secuencia).fetch().rowsUpdated().then();
    }

    @Override
    public Mono<Set<UUID>> confirmados(Collection<UUID> eventIds) {
        if (eventIds.isEmpty()) {
            return Mono.just(Set.of());
        }
        return db.sql("SELECT event_id FROM outbox WHERE estado_crm = 'CONFIRMADO' AND event_id IN (:ids)")
                .bind("ids", eventIds)
                .map((row, md) -> row.get("event_id", UUID.class))
                .all()
                .collect(Collectors.toSet());
    }

    @Override
    public Mono<Void> marcarConfirmados(Collection<EventoEnvio> eventos, String sello) {
        if (eventos.isEmpty()) {
            return Mono.empty();
        }
        List<UUID> ids = eventos.stream().map(EventoEnvio::eventId).toList();
        Set<String> guias = eventos.stream().map(EventoEnvio::guia).collect(Collectors.toSet());
        return db.sql("UPDATE outbox SET estado_crm = 'CONFIRMADO', sello_crm = :sello, detalle = NULL "
                        + "WHERE event_id IN (:ids)")
                .bind("sello", sello).bind("ids", ids).fetch().rowsUpdated()
                .then(db.sql("UPDATE envio SET sello_crm = :sello WHERE guia IN (:guias)")
                        .bind("sello", sello).bind("guias", guias).fetch().rowsUpdated())
                .then()
                .as(tx::transactional);
    }

    @Override
    public Mono<Void> marcarEstado(Collection<UUID> eventIds, EstadoCrm estado, String detalle) {
        if (eventIds.isEmpty()) {
            return Mono.empty();
        }
        String recortado = detalle == null ? null : detalle.substring(0, Math.min(detalle.length(), 1000));
        Mono<Long> update = recortado == null
                ? db.sql("UPDATE outbox SET estado_crm = :estado, detalle = NULL WHERE event_id IN (:ids)")
                        .bind("estado", estado.name()).bind("ids", eventIds).fetch().rowsUpdated()
                : db.sql("UPDATE outbox SET estado_crm = :estado, detalle = :detalle WHERE event_id IN (:ids)")
                        .bind("estado", estado.name()).bind("detalle", recortado).bind("ids", eventIds)
                        .fetch().rowsUpdated();
        return update.then();
    }

    @Override
    public Flux<EventoEnvio> pendientesReenvio(String guia) {
        return db.sql("SELECT " + COLUMNAS + " FROM outbox WHERE guia = :guia "
                        + "AND estado_crm IN ('RETENIDO', 'FALLIDO') ORDER BY secuencia")
                .bind("guia", guia)
                .map((row, md) -> aEvento(row))
                .all();
    }

    private static EventoEnvio aEvento(Row row) {
        return new EventoEnvio(
                row.get("secuencia", Long.class),
                row.get("event_id", UUID.class),
                row.get("guia", String.class),
                EstadoEnvio.valueOf(row.get("estado", String.class)),
                row.get("fecha_hora", OffsetDateTime.class).toInstant());
    }
}
