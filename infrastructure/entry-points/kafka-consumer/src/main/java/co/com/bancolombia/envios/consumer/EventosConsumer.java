package co.com.bancolombia.envios.consumer;

import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.usecase.enviarcrm.EnviarCambiosCrmUseCase;
import jakarta.annotation.PreDestroy;
import lombok.extern.java.Log;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.kafka.receiver.KafkaReceiver;
import reactor.kafka.receiver.ReceiverOptions;
import reactor.kafka.receiver.ReceiverRecord;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

/**
 * Consume los eventos de Kafka y los envia al CRM por lotes. Un solo hilo logico por instancia (concatMap) conserva el
 * orden y respeta el limite de 25 llamadas simultaneas. El offset se confirma solo despues de procesar el lote; si algo
 * falla se vuelve a leer, y el caso de uso ignora lo que el CRM ya confirmo.
 */
@Log
@Component
@EnableConfigurationProperties(KafkaConsumerProperties.class)
public class EventosConsumer {

    private final KafkaConsumerProperties props;
    private final EnviarCambiosCrmUseCase enviarCambios;
    private final AtomicReference<Disposable> suscripcion = new AtomicReference<>();

    public EventosConsumer(KafkaConsumerProperties props, EnviarCambiosCrmUseCase enviarCambios) {
        this.props = props;
        this.enviarCambios = enviarCambios;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void iniciar() {
        if (!props.consumerEnabled()) {
            log.info("Consumidor Kafka deshabilitado");
            return;
        }
        suscripcion.set(KafkaReceiver.create(opciones()).receive()
                .bufferTimeout(props.batchSize(), props.batchWait(), true)
                .concatMap(this::procesar)
                // Ante cualquier fallo (BD, broker) se reconecta con espera creciente; no se pierde nada porque
                // los offsets sin confirmar se vuelven a entregar.
                .retryWhen(Retry.backoff(Long.MAX_VALUE, Duration.ofSeconds(1)).maxBackoff(Duration.ofSeconds(30))
                        .doBeforeRetry(s -> log.log(Level.WARNING, "Consumidor reiniciando por: " + s.failure())))
                .subscribe());
        log.info("Consumidor Kafka iniciado en el topic " + props.topic());
    }

    private Mono<Void> procesar(List<ReceiverRecord<String, String>> registros) {
        List<EventoEnvio> eventos = registros.stream().map(this::leer).filter(java.util.Objects::nonNull).toList();
        return enviarCambios.ejecutar(eventos)
                .doOnSuccess(v -> registros.forEach(r -> r.receiverOffset().acknowledge()));
    }

    /** Un mensaje ilegible no debe bloquear la particion: se registra y se descarta. */
    private EventoEnvio leer(ReceiverRecord<String, String> registro) {
        try {
            return EventoEnvio.deserializar(registro.value());
        } catch (RuntimeException e) {
            log.log(Level.SEVERE, "Mensaje descartado (offset %d): %s".formatted(registro.offset(), e.getMessage()));
            return null;
        }
    }

    private ReceiverOptions<String, String> opciones() {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, props.bootstrapServers());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, props.groupId());
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        config.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, props.batchSize());
        config.putAll(props.client());
        return ReceiverOptions.<String, String>create(config)
                .subscription(List.of(props.topic()))
                .commitInterval(Duration.ofSeconds(1));
    }

    @PreDestroy
    public void detener() {
        Disposable actual = suscripcion.get();
        if (actual != null) {
            actual.dispose();
        }
    }
}
