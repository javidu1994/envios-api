package co.com.bancolombia.envios.model.exception;

public class CambioDuplicadoException extends DomainException {
    public CambioDuplicadoException(String mensaje) {
        super("CAMBIO_DUPLICADO", mensaje);
    }
}
