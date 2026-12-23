package co.com.bancolombia.envios.consumer;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Map;

/** Mismo prefijo "kafka" que el productor: cluster (MSK) y topic compartidos. */
@ConfigurationProperties(prefix = "kafka")
public record KafkaConsumerProperties(String bootstrapServers, String topic, String groupId,
                                      Map<String, String> client, Boolean consumerEnabled,
                                      Integer batchSize, Duration batchWait) {

    public KafkaConsumerProperties {
        topic = topic == null ? "envios-estados" : topic;
        groupId = groupId == null ? "envios-api-crm" : groupId;
        client = client == null ? Map.of() : client;
        consumerEnabled = consumerEnabled == null || consumerEnabled;
        batchSize = batchSize == null ? 200 : batchSize;
        batchWait = batchWait == null ? Duration.ofSeconds(1) : batchWait;
    }
}
