package co.com.bancolombia.envios.model.envio;

import java.time.Duration;

/** Parametros de envio al CRM: tamano maximo de lote (limite del CRM: 200), reintentos y espera inicial. */
public record PoliticaEnvioCrm(int maxLote, int maxReintentos, Duration esperaInicial) {

    public static final int LIMITE_CRM_POR_LLAMADA = 200;

    public PoliticaEnvioCrm {
        if (maxLote < 1 || maxLote > LIMITE_CRM_POR_LLAMADA) {
            throw new IllegalArgumentException("maxLote debe estar entre 1 y " + LIMITE_CRM_POR_LLAMADA);
        }
        if (maxReintentos < 0) {
            throw new IllegalArgumentException("maxReintentos no puede ser negativo");
        }
    }
}
