package co.com.bancolombia.envios.s3;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Convierte un flujo de bytes en lineas de texto sin acumular el archivo: solo retiene la linea parcial. Separa por el
 * byte 0x0A, que en UTF-8 nunca forma parte de un caracter multibyte, asi que no corta caracteres a la mitad.
 */
final class LectorLineas {

    private LectorLineas() {
    }

    static Flux<String> aLineas(Flux<ByteBuffer> bytes) {
        return Flux.defer(() -> {
            ByteArrayOutputStream pendiente = new ByteArrayOutputStream();
            return bytes
                    .concatMapIterable(buffer -> extraer(buffer, pendiente))
                    .concatWith(Mono.defer(() -> pendiente.size() > 0
                            ? Mono.just(decodificar(pendiente))
                            : Mono.empty()));
        });
    }

    private static List<String> extraer(ByteBuffer buffer, ByteArrayOutputStream pendiente) {
        List<String> lineas = new ArrayList<>();
        while (buffer.hasRemaining()) {
            byte actual = buffer.get();
            if (actual == '\n') {
                lineas.add(decodificar(pendiente));
                pendiente.reset();
            } else {
                pendiente.write(actual);
            }
        }
        return lineas;
    }

    private static String decodificar(ByteArrayOutputStream pendiente) {
        String linea = pendiente.toString(StandardCharsets.UTF_8);
        return linea.endsWith("\r") ? linea.substring(0, linea.length() - 1) : linea;
    }
}
