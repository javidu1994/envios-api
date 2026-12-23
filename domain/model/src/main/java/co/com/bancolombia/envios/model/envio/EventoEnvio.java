package co.com.bancolombia.envios.model.envio;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento del outbox: un cambio de estado listo para publicarse. {@code secuencia} define el orden global y
 * {@code eventId} es la clave de idempotencia.
 */
public record EventoEnvio(long secuencia, UUID eventId, String guia, EstadoEnvio estado, Instant fechaHora) {

    private static final String SEPARADOR = "|";

    /** Formato del mensaje en Kafka: secuencia|eventId|guia|ESTADO|fechaHoraIso. */
    public String serializar() {
        return String.join(SEPARADOR, String.valueOf(secuencia), eventId.toString(), guia, estado.name(),
                fechaHora.toString());
    }

    public static EventoEnvio deserializar(String mensaje) {
        if (mensaje == null) {
            throw new IllegalArgumentException("mensaje nulo");
        }
        String[] partes = mensaje.split("\\|", -1);
        if (partes.length != 5) {
            throw new IllegalArgumentException("mensaje con formato invalido: " + mensaje);
        }
        return new EventoEnvio(Long.parseLong(partes[0]), UUID.fromString(partes[1]), partes[2],
                EstadoEnvio.valueOf(partes[3]), Instant.parse(partes[4]));
    }

    public CambioEstado comoCambio() {
        return new CambioEstado(guia, estado, fechaHora);
    }
}
