package co.com.bancolombia.envios.jobs;

import co.com.bancolombia.envios.usecase.cargarcsv.CargarCsvUseCase;
import co.com.bancolombia.envios.usecase.publicaroutbox.PublicarOutboxUseCase;
import jakarta.annotation.PreDestroy;
import lombok.extern.java.Log;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * Publicador del outbox (Postgres -> Kafka) y sondeo de CSV nuevos. Cada corrida espera a que termine la anterior
 * (concatMap + onBackpressureDrop), asi nunca hay dos publicaciones simultaneas que alteren el orden.
 */
@Log
@Component
@EnableConfigurationProperties(JobsProperties.class)
public class JobsRunner {

    private final JobsProperties props;
    private final PublicarOutboxUseCase publicarOutbox;
    private final CargarCsvUseCase cargarCsv;
    private final List<Disposable> tareas = new ArrayList<>();

    public JobsRunner(JobsProperties props, PublicarOutboxUseCase publicarOutbox, CargarCsvUseCase cargarCsv) {
        this.props = props;
        this.publicarOutbox = publicarOutbox;
        this.cargarCsv = cargarCsv;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void iniciar() {
        if (!props.enabled()) {
            log.info("Jobs deshabilitados");
            return;
        }
        tareas.add(Flux.interval(props.outboxIntervalo())
                .onBackpressureDrop()
                .concatMap(t -> publicarOutbox.ejecutar(props.outboxLote())
                        .doOnNext(n -> {
                            if (n > 0) {
                                log.info("Outbox: %d eventos publicados".formatted(n));
                            }
                        })
                        .onErrorResume(e -> {
                            // Broker caido: el outbox conserva los eventos y se reintenta en la siguiente corrida.
                            log.log(Level.WARNING, "No se pudo publicar el outbox: " + e.getMessage());
                            return Mono.empty();
                        }))
                .subscribe());

        tareas.add(Flux.interval(props.csvIntervalo())
                .onBackpressureDrop()
                .concatMap(t -> cargarCsv.ejecutar()
                        .doOnNext(r -> log.info("CSV %s: leidas=%d cargadas=%d duplicadas=%d rechazadas=%d %s"
                                .formatted(r.archivo(), r.filasLeidas(), r.cargadas(), r.duplicadas(), r.rechazadas(),
                                        r.archivoValido() ? "" : "ARCHIVO RECHAZADO: " + r.errorArchivo())))
                        .onErrorResume(e -> {
                            log.log(Level.WARNING, "Fallo el procesamiento de CSV: " + e.getMessage());
                            return Mono.empty();
                        }))
                .subscribe());
        log.info("Jobs iniciados (outbox y CSV)");
    }

    @PreDestroy
    public void detener() {
        tareas.forEach(Disposable::dispose);
    }
}
