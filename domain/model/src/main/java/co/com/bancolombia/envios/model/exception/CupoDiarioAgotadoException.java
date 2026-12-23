package co.com.bancolombia.envios.model.exception;

/** Se alcanzo el limite diario de llamadas al CRM: los cambios quedan en cola hasta que haya cupo. */
public class CupoDiarioAgotadoException extends DomainException {
    public CupoDiarioAgotadoException() {
        super("CUPO_DIARIO_AGOTADO", "Se alcanzo el limite diario de llamadas al CRM");
    }
}
