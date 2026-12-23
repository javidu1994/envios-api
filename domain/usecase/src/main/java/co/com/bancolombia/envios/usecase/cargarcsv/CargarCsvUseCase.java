package co.com.bancolombia.envios.usecase.cargarcsv;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.envio.PoliticaCargaCsv;
import co.com.bancolombia.envios.model.envio.ReporteCarga;
import co.com.bancolombia.envios.model.exception.CambioDuplicadoException;
import co.com.bancolombia.envios.model.gateways.ArchivoGateway;
import co.com.bancolombia.envios.usecase.registrarcambio.RegistrarCambioEstadoUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.java.Log;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Procesa los CSV de los aliados (encabezado {@code guia,estado,fechaHora}). Lee en streaming y registra por lotes.
 * Una fila con error se aparta en el reporte y el resto continua; una fila ya cargada cuenta como duplicada, asi que
 * reprocesar un archivo interrumpido o subido dos veces no crea envios repetidos.
 */
@Log
@RequiredArgsConstructor
public class CargarCsvUseCase {

    static final String ENCABEZADO = "guia,estado,fechahora";
    static final int MAX_MUESTRA_RECHAZADAS = 50;

    private final ArchivoGateway archivos;
    private final RegistrarCambioEstadoUseCase registrar;
    private final PoliticaCargaCsv politica;

    /** Procesa todos los archivos pendientes, uno a la vez. */
    public Flux<ReporteCarga> ejecutar() {
        return archivos.listarPendientes().concatMap(this::procesar);
    }

    public Mono<ReporteCarga> procesar(String clave) {
        Acumulador acc = new Acumulador(clave);
        return archivos.leerLineas(clave)
                .switchOnFirst((primera, lineas) -> {
                    if (!primera.hasValue() || !ENCABEZADO.equalsIgnoreCase(limpiar(primera.get()))) {
                        acc.errorArchivo = "Formato invalido: se esperaba el encabezado 'guia,estado,fechaHora'";
                        return Flux.empty();
                    }
                    return lineas.skip(1);
                })
                .filter(linea -> !linea.isBlank())
                .buffer(politica.tamanoLote())
                .concatMap(lote -> procesarLote(lote, acc))
                .then(Mono.defer(() -> cerrar(clave, acc)));
    }

    private Mono<Void> procesarLote(List<String> lote, Acumulador acc) {
        return Flux.fromIterable(lote)
                .concatMap(linea -> registrarFila(linea, acc))
                .then(Mono.fromRunnable(() ->
                        log.info("%s: lote confirmado (%d filas leidas)".formatted(acc.archivo, acc.leidas))));
    }

    private Mono<Void> registrarFila(String linea, Acumulador acc) {
        acc.leidas++;
        CambioEstado cambio;
        try {
            cambio = parsear(linea);
        } catch (RuntimeException e) {
            acc.rechazar(linea, e.getMessage());
            return Mono.empty();
        }
        return registrar.ejecutar(cambio)
                .doOnSuccess(c -> acc.cargadas++)
                .onErrorResume(CambioDuplicadoException.class, e -> {
                    acc.duplicadas++;
                    return Mono.empty();
                })
                .onErrorResume(co.com.bancolombia.envios.model.exception.DomainException.class, e -> {
                    acc.rechazar(linea, e.getMessage());
                    return Mono.empty();
                })
                .then();
    }

    private Mono<ReporteCarga> cerrar(String clave, Acumulador acc) {
        ReporteCarga reporte = acc.reporte();
        Mono<Void> mover = reporte.archivoValido() ? archivos.marcarProcesado(clave) : archivos.marcarRechazado(clave);
        return mover.thenReturn(reporte);
    }

    private static CambioEstado parsear(String linea) {
        String[] campos = linea.split(",", -1);
        if (campos.length != 3 || campos[0].isBlank()) {
            throw new IllegalArgumentException("fila con formato invalido");
        }
        try {
            return new CambioEstado(campos[0].trim(), EstadoEnvio.desde(campos[1]), Instant.parse(campos[2].trim()));
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("fecha y hora invalida: " + campos[2]);
        }
    }

    private static String limpiar(String linea) {
        return linea.replace("\uFEFF", "").replace(" ", "").trim();
    }

    private static final class Acumulador {
        private final String archivo;
        private long leidas;
        private long cargadas;
        private long duplicadas;
        private long rechazadas;
        private final List<String> muestra = new ArrayList<>();
        private String errorArchivo;

        private Acumulador(String archivo) {
            this.archivo = archivo;
        }

        private void rechazar(String linea, String motivo) {
            rechazadas++;
            if (muestra.size() < MAX_MUESTRA_RECHAZADAS) {
                muestra.add(linea + " -> " + motivo);
            }
        }

        private ReporteCarga reporte() {
            return new ReporteCarga(archivo, leidas, cargadas, duplicadas, rechazadas, List.copyOf(muestra),
                    errorArchivo);
        }
    }
}
