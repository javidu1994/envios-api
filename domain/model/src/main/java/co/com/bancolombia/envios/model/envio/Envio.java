package co.com.bancolombia.envios.model.envio;

import java.time.Instant;

/**
 * Estado actual de un envio. {@code selloCrm} es el x-sello-guayacan de la ultima confirmacion del CRM;
 * {@code bloqueado} indica que un cambio agoto sus reintentos y los siguientes estan retenidos.
 */
public record Envio(String guia, EstadoEnvio estadoActual, Instant actualizadoEn, String selloCrm, boolean bloqueado) {
}
