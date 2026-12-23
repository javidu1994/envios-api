package co.com.bancolombia.envios.model.exception;

public class TransicionInvalidaException extends DomainException {
    public TransicionInvalidaException(String mensaje) {
        super("TRANSICION_INVALIDA", mensaje);
    }
}
