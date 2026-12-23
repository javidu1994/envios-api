package co.com.bancolombia.envios.model.envio;

/** Situacion de un evento frente al CRM. */
public enum EstadoCrm {
    PENDIENTE,
    CONFIRMADO,
    /** No se envio porque el envio esta bloqueado o se agoto el cupo diario; espera reenvio. */
    RETENIDO,
    /** Agoto reintentos y se envio a la cola de errores. */
    FALLIDO
}
