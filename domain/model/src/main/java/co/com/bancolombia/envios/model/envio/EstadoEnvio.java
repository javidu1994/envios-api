package co.com.bancolombia.envios.model.envio;

import co.com.bancolombia.envios.model.exception.EstadoInvalidoException;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Los seis estados del envio, en el orden en que deben registrarse.
 */
public enum EstadoEnvio {
    RECOGIDO("Recogido"),
    EN_SEDE("En sede"),
    EN_DESPACHO("En despacho"),
    PENDIENTE_ENVIO("Pendiente envio"),
    EN_CAMINO("En camino"),
    ENTREGADO("Entregado");

    private final String etiqueta;

    EstadoEnvio(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    public int orden() {
        return ordinal();
    }

    public Optional<EstadoEnvio> siguiente() {
        EstadoEnvio[] todos = values();
        return ordinal() + 1 < todos.length ? Optional.of(todos[ordinal() + 1]) : Optional.empty();
    }

    /** Acepta el nombre del enum ("EN_SEDE") o la etiqueta ("En sede"), sin importar tildes ni mayusculas. */
    public static EstadoEnvio desde(String valor) {
        if (valor == null || valor.isBlank()) {
            throw new EstadoInvalidoException(valor);
        }
        String normalizado = normalizar(valor);
        return Arrays.stream(values())
                .filter(e -> normalizar(e.name()).equals(normalizado) || normalizar(e.etiqueta).equals(normalizado))
                .findFirst()
                .orElseThrow(() -> new EstadoInvalidoException(valor));
    }

    private static String normalizar(String texto) {
        String sinTildes = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.toUpperCase(Locale.ROOT).replace(' ', '_');
    }
}
