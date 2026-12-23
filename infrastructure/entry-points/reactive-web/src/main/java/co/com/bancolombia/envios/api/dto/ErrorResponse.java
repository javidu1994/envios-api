package co.com.bancolombia.envios.api.dto;

import java.time.Instant;

public record ErrorResponse(String codigo, String mensaje, Instant fecha) {
    public static ErrorResponse de(String codigo, String mensaje) {
        return new ErrorResponse(codigo, mensaje, Instant.now());
    }
}
