package co.com.bancolombia.envios.model.envio;

/** Cuantas filas del CSV se procesan por lote (y se registra el avance). */
public record PoliticaCargaCsv(int tamanoLote) {

    public PoliticaCargaCsv {
        if (tamanoLote < 1) {
            throw new IllegalArgumentException("tamanoLote debe ser positivo");
        }
    }
}
