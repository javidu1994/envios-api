package co.com.bancolombia.envios.model.exception;

/** El CRM no respondio o respondio 5xx/429: es un error reintentable. */
public class CrmNoDisponibleException extends DomainException {
    public CrmNoDisponibleException(String mensaje, Throwable causa) {
        super("CRM_NO_DISPONIBLE", mensaje);
        if (causa != null) {
            initCause(causa);
        }
    }
}
