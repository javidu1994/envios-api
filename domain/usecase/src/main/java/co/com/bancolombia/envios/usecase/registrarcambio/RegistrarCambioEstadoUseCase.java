package co.com.bancolombia.envios.usecase.registrarcambio;

import co.com.bancolombia.envios.model.envio.CambioEstado;
import co.com.bancolombia.envios.model.envio.Envio;
import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.exception.CambioDuplicadoException;
import co.com.bancolombia.envios.model.exception.DatosInvalidosException;
import co.com.bancolombia.envios.model.exception.TransicionInvalidaException;
import co.com.bancolombia.envios.model.gateways.EnvioRepository;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

import java.util.Optional;
import java.util.UUID;

/**
 * Registra un cambio de estado. Reglas: el primer estado es Recogido; cada estado debe ser el siguiente al actual;
 * repetir un estado ya registrado es un duplicado (no se guarda dos veces).
 */
@RequiredArgsConstructor
public class RegistrarCambioEstadoUseCase {

    private final EnvioRepository envios;

    public Mono<CambioEstado> ejecutar(CambioEstado cambio) {
        return Mono.defer(() -> {
            validarDatos(cambio);
            return envios.buscar(cambio.guia())
                    .map(Optional::of)
                    .defaultIfEmpty(Optional.empty())
                    .flatMap(actual -> registrar(cambio, actual.map(Envio::estadoActual).orElse(null)));
        });
    }

    private Mono<CambioEstado> registrar(CambioEstado cambio, EstadoEnvio previo) {
        validarTransicion(cambio, previo);
        return envios.registrar(cambio, previo, UUID.randomUUID())
                .flatMap(guardado -> Boolean.TRUE.equals(guardado)
                        ? Mono.just(cambio)
                        : Mono.error(new CambioDuplicadoException(
                                "El cambio '%s' del envio %s ya fue registrado".formatted(
                                        cambio.estado().etiqueta(), cambio.guia()))));
    }

    private static void validarDatos(CambioEstado cambio) {
        if (cambio == null || cambio.guia() == null || cambio.guia().isBlank()) {
            throw new DatosInvalidosException("La guia es obligatoria");
        }
        if (cambio.estado() == null) {
            throw new DatosInvalidosException("El estado es obligatorio");
        }
        if (cambio.fechaHora() == null) {
            throw new DatosInvalidosException("La fecha y hora son obligatorias");
        }
    }

    private static void validarTransicion(CambioEstado cambio, EstadoEnvio previo) {
        if (previo == null) {
            if (cambio.estado() != EstadoEnvio.RECOGIDO) {
                throw new TransicionInvalidaException(
                        "Un envio nuevo debe iniciar en 'Recogido', no en '%s'".formatted(cambio.estado().etiqueta()));
            }
            return;
        }
        if (cambio.estado().orden() <= previo.orden()) {
            throw new CambioDuplicadoException("El estado '%s' del envio %s ya fue registrado (actual: '%s')"
                    .formatted(cambio.estado().etiqueta(), cambio.guia(), previo.etiqueta()));
        }
        if (cambio.estado() != previo.siguiente().orElse(null)) {
            throw new TransicionInvalidaException("No se puede pasar de '%s' a '%s'; el siguiente estado es '%s'"
                    .formatted(previo.etiqueta(), cambio.estado().etiqueta(),
                            previo.siguiente().map(EstadoEnvio::etiqueta).orElse("-")));
        }
    }
}
