package co.com.bancolombia.envios.r2dbc;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

@Repository
public class EnvioR2dbcAdapter implements EnvioRepository {

    private final DatabaseClient db;
    private final TransactionalOperator tx;

    public EnvioR2dbcAdapter(DatabaseClient db, ReactiveTransactionManager transactionManager) {
        this.db = db;
        this.tx = TransactionalOperator.create(transactionManager);
    }

    @Override
    public Mono<Envio> buscar(String guia) {
        return db.sql("SELECT guia, estado_actual, actualizado_en, sello_crm, bloqueado FROM envio WHERE guia = :guia")
                .bind("guia", guia)
                .map((row, md) -> new Envio(
                        row.get("guia", String.class),
                        EstadoEnvio.valueOf(row.get("estado_actual", String.class)),
                        row.get("actualizado_en", OffsetDateTime.class).toInstant(),
                        row.get("sello_crm", String.class),
                        Boolean.TRUE.equals(row.get("bloqueado", Boolean.class))))
                .one();
    }

    @Override
    public Flux<CambioEstado> historial(String guia) {
        return db.sql("SELECT guia, estado, fecha_hora FROM historial_estado WHERE guia = :guia ORDER BY id")
                .bind("guia", guia)
                .map((row, md) -> new CambioEstado(
                        row.get("guia", String.class),
                        EstadoEnvio.valueOf(row.get("estado", String.class)),
                        row.get("fecha_hora", OffsetDateTime.class).toInstant()))
                .all();
    }

    @Override
    public Mono<Boolean> registrar(CambioEstado cambio, EstadoEnvio previo, UUID eventId) {
        OffsetDateTime fecha = cambio.fechaHora().atOffset(ZoneOffset.UTC);
        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);

        Mono<Long> actualizarEnvio = previo == null
                ? db.sql("INSERT INTO envio (guia, estado_actual, actualizado_en) VALUES (:guia, :estado, :ahora) "
                        + "ON CONFLICT (guia) DO NOTHING")
                        .bind("guia", cambio.guia()).bind("estado", cambio.estado().name()).bind("ahora", ahora)
                        .fetch().rowsUpdated()
                : db.sql("UPDATE envio SET estado_actual = :estado, actualizado_en = :ahora "
                        + "WHERE guia = :guia AND estado_actual = :previo")
                        .bind("guia", cambio.guia()).bind("estado", cambio.estado().name()).bind("ahora", ahora)
                        .bind("previo", previo.name())
                        .fetch().rowsUpdated();

        Mono<Boolean> guardar = actualizarEnvio.flatMap(filas -> {
            if (filas == 0) {
                return Mono.just(false); // otro proceso se adelanto: no se guarda nada
            }
            return db.sql("INSERT INTO historial_estado (guia, estado, fecha_hora) VALUES (:guia, :estado, :fecha)")
                    .bind("guia", cambio.guia()).bind("estado", cambio.estado().name()).bind("fecha", fecha)
                    .fetch().rowsUpdated()
                    .then(db.sql("INSERT INTO outbox (event_id, guia, estado, fecha_hora) "
                                    + "VALUES (:id, :guia, :estado, :fecha)")
                            .bind("id", eventId).bind("guia", cambio.guia())
                            .bind("estado", cambio.estado().name()).bind("fecha", fecha)
                            .fetch().rowsUpdated())
                    .thenReturn(true);
        });

        return guardar.as(tx::transactional)
                .onErrorResume(DataIntegrityViolationException.class, e -> Mono.just(false));
    }

    @Override
    public Mono<Set<String>> bloqueados(Collection<String> guias) {
        if (guias.isEmpty()) {
            return Mono.just(Set.of());
        }
        return db.sql("SELECT guia FROM envio WHERE bloqueado = TRUE AND guia IN (:guias)")
                .bind("guias", guias)
                .map((row, md) -> row.get("guia", String.class))
                .all()
                .collect(java.util.stream.Collectors.toSet());
    }

    @Override
    public Mono<Void> bloquear(Collection<String> guias) {
        return cambiarBloqueo(guias, true);
    }

    @Override
    public Mono<Void> desbloquear(String guia) {
        return cambiarBloqueo(Set.of(guia), false);
    }

    private Mono<Void> cambiarBloqueo(Collection<String> guias, boolean bloqueado) {
        if (guias.isEmpty()) {
            return Mono.empty();
        }
        return db.sql("UPDATE envio SET bloqueado = :bloqueado WHERE guia IN (:guias)")
                .bind("bloqueado", bloqueado).bind("guias", guias)
                .fetch().rowsUpdated().then();
    }
}
