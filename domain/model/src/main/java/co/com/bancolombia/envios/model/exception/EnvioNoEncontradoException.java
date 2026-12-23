package co.com.bancolombia.envios.model.exception;

public class EnvioNoEncontradoException extends DomainException {
    public EnvioNoEncontradoException(String guia) {
        super("ENVIO_NO_ENCONTRADO", "No existe un envio con la guia " + guia);
    }
}
