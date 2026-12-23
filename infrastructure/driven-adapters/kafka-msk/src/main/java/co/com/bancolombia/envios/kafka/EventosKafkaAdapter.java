package co.com.bancolombia.envios.kafka;

import co.com.bancolombia.envios.model.envio.EventoEnvio;
import co.com.bancolombia.envios.model.gateways.EventosGateway;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.kafka.sender.KafkaSender;
import reactor.kafka.sender.SenderRecord;

import java.nio.charset.StandardCharsets;

@Component
public class EventosKafkaAdapter implements EventosGateway {

    private final KafkaSender<String, String> sender;
    private final KafkaAdapterProperties props;

    public EventosKafkaAdapter(KafkaSender<String, String> sender, KafkaAdapterProperties props) {
        this.sender = sender;
        this.props = props;
    }

    @Override
    public Mono<Void> publicar(EventoEnvio evento) {
        return enviar(new ProducerRecord<>(props.topic(), evento.guia(), evento.serializar()));
    }

    @Override
    public Mono<Void> publicarEnDlq(EventoEnvio evento, String motivo) {
        ProducerRecord<String, String> registro =
                new ProducerRecord<>(props.dlqTopic(), evento.guia(), evento.serializar());
        registro.headers().add(new RecordHeader("motivo",
                String.valueOf(motivo).getBytes(StandardCharsets.UTF_8)));
        return enviar(registro);
    }

    /** Completa solo cuando el broker confirma; si no, falla para que el llamador no marque el evento como enviado. */
    private Mono<Void> enviar(ProducerRecord<String, String> registro) {
        return sender.send(Mono.just(SenderRecord.create(registro, registro.key())))
                .next()
                .flatMap(resultado -> resultado.exception() == null
                        ? Mono.<Void>empty()
                        : Mono.<Void>error(resultado.exception()));
    }
}
