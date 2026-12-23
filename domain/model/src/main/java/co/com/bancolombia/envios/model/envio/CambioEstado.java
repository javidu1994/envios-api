package co.com.bancolombia.envios.model.envio;

import java.time.Instant;

/** Un cambio de estado de un envio: guia, nuevo estado y fecha/hora en que ocurrio. */
public record CambioEstado(String guia, EstadoEnvio estado, Instant fechaHora) {
}
