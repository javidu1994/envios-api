package co.com.bancolombia.envios.model.exception;

public class DatosInvalidosException extends DomainException {
    public DatosInvalidosException(String mensaje) {
        super("DATOS_INVALIDOS", mensaje);
    }
}
