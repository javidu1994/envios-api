package co.com.bancolombia.envios.api.dto;

import co.com.bancolombia.envios.model.envio.Envio;

import java.time.Instant;

public record EnvioResponse(String guia, String estadoActual, String etiqueta, Instant actualizadoEn,
                            String selloCrm, boolean bloqueado) {
    public static EnvioResponse desde(Envio e) {
        return new EnvioResponse(e.guia(), e.estadoActual().name(), e.estadoActual().etiqueta(), e.actualizadoEn(),
                e.selloCrm(), e.bloqueado());
    }
}
