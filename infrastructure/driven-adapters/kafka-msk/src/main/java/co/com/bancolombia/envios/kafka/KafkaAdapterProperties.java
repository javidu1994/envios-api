package co.com.bancolombia.envios.kafka;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * Configuracion del cluster Kafka (Amazon MSK en AWS, Apache Kafka en local).
 * {@code client} admite cualquier propiedad del cliente Kafka (p. ej. security.protocol, sasl.mechanism).
 */
@ConfigurationProperties(prefix = "kafka")
public record KafkaAdapterProperties(String bootstrapServers, String topic, String dlqTopic, Map<String, String> client) {

    public KafkaAdapterProperties {
        topic = topic == null ? "envios-estados" : topic;
        dlqTopic = dlqTopic == null ? "envios-estados-dlq" : dlqTopic;
        client = client == null ? Map.of() : client;
    }
}
