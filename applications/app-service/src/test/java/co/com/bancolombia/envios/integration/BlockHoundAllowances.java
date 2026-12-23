package co.com.bancolombia.envios.integration;

import reactor.blockhound.BlockHound;
import reactor.blockhound.integration.BlockHoundIntegration;

/**
 * BlockHound (activo en las pruebas) falla ante cualquier I/O bloqueante en hilos reactivos. Spring lee schema.sql
 * del classpath al arrancar, antes de atender trafico; eso no es codigo de la aplicacion, asi que se permite aqui.
 */
public class BlockHoundAllowances implements BlockHoundIntegration {

    @Override
    public void applyTo(BlockHound.Builder builder) {
        builder.allowBlockingCallsInside("org.springframework.core.io.buffer.DataBufferUtils$ReadableByteChannelGenerator",
                "accept");
    }
}
