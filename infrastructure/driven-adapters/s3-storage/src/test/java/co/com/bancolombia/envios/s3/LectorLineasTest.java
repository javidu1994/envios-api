package co.com.bancolombia.envios.s3;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

class LectorLineasTest {

    private static ByteBuffer bytes(String texto) {
        return ByteBuffer.wrap(texto.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void unePartesYSeparaLineasQueCruzanBuffers() {
        Flux<ByteBuffer> origen = Flux.just(bytes("guia,estado\nG1,Rec"), bytes("ogido\r\nG2,En sede"), bytes("\n"));

        StepVerifier.create(LectorLineas.aLineas(origen))
                .expectNext("guia,estado", "G1,Recogido", "G2,En sede")
                .verifyComplete();
    }

    @Test
    void emiteLaUltimaLineaSinSaltoFinal() {
        StepVerifier.create(LectorLineas.aLineas(Flux.just(bytes("a\nb"))))
                .expectNext("a", "b")
                .verifyComplete();
    }

    @Test
    void noCortaCaracteresMultibyteEntreBuffers() {
        byte[] envio = "G1,Pendiente envío\n".getBytes(StandardCharsets.UTF_8);
        int corte = new String(envio, StandardCharsets.UTF_8).indexOf('í');
        ByteBuffer a = ByteBuffer.wrap(envio, 0, corte + 1); // corta justo en medio de la 'í' (2 bytes)
        ByteBuffer b = ByteBuffer.wrap(envio, corte + 1, envio.length - corte - 1);

        StepVerifier.create(LectorLineas.aLineas(Flux.just(a, b)))
                .expectNext("G1,Pendiente envío")
                .verifyComplete();
    }

    @Test
    void archivoVacioNoEmiteLineas() {
        StepVerifier.create(LectorLineas.aLineas(Flux.empty())).verifyComplete();
    }
}
