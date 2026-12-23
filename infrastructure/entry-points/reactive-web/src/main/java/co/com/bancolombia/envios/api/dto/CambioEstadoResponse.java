package co.com.bancolombia.envios.api.dto;

import co.com.bancolombia.envios.model.envio.CambioEstado;

import java.time.Instant;

public record CambioEstadoResponse(String guia, String estado, String etiqueta, Instant fechaHora) {
    public static CambioEstadoResponse desde(CambioEstado c) {
        return new CambioEstadoResponse(c.guia(), c.estado().name(), c.estado().etiqueta(), c.fechaHora());
    }
}
