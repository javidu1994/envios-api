package co.com.bancolombia.envios.api.dto;

import java.time.Instant;

/** Cuerpo de POST /api/envios/{guia}/estados. El estado acepta "EN_SEDE" o "En sede". */
public record CambioEstadoRequest(String estado, Instant fechaHora) {
}
