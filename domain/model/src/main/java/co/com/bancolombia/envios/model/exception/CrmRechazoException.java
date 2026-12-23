package co.com.bancolombia.envios.model.exception;

/** El CRM rechazo el lote (4xx o respuesta sin sello): reintentar no ayuda. */
public class CrmRechazoException extends DomainException {
    public CrmRechazoException(String mensaje) {
        super("CRM_RECHAZO", mensaje);
    }
}
