package co.com.bancolombia.envios.jobs;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Tareas periodicas. En produccion el CSV lo dispara EventBridge + Batch; en local se detecta por sondeo. */
@ConfigurationProperties(prefix = "app.jobs")
public record JobsProperties(Boolean enabled, Duration outboxIntervalo, Integer outboxLote,
                             Duration csvIntervalo) {

    public JobsProperties {
        enabled = enabled == null || enabled;
        outboxIntervalo = outboxIntervalo == null ? Duration.ofSeconds(1) : outboxIntervalo;
        outboxLote = outboxLote == null ? 200 : outboxLote;
        csvIntervalo = csvIntervalo == null ? Duration.ofSeconds(10) : csvIntervalo;
    }
}
