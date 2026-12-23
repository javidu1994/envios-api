package co.com.bancolombia.envios.model.envio;

import java.util.List;

/** Resultado de procesar un CSV: filas cargadas, duplicadas (ya existian) y rechazadas (con una muestra del motivo). */
public record ReporteCarga(String archivo, long filasLeidas, long cargadas, long duplicadas, long rechazadas,
                           List<String> muestraRechazadas, String errorArchivo) {

    public boolean archivoValido() {
        return errorArchivo == null;
    }
}
