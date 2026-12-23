package co.com.bancolombia.envios.model.exception;

public class EstadoInvalidoException extends DomainException {
    public EstadoInvalidoException(String valor) {
        super("ESTADO_INVALIDO", "Estado desconocido: '" + valor + "'. Validos: Recogido, En sede, En despacho, "
                + "Pendiente envio, En camino, Entregado");
    }
}
