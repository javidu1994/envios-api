package co.com.bancolombia.envios.usecase.registrarcambio;

import co.com.bancolombia.envios.model.envio.EstadoEnvio;
import co.com.bancolombia.envios.model.exception.EstadoInvalidoException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EstadoEnvioTest {

    @Test
    void interpretaNombreYEtiquetaSinTildesNiMayusculas() {
        assertEquals(EstadoEnvio.EN_SEDE, EstadoEnvio.desde("En sede"));
        assertEquals(EstadoEnvio.PENDIENTE_ENVIO, EstadoEnvio.desde("pendiente envío"));
        assertEquals(EstadoEnvio.ENTREGADO, EstadoEnvio.desde("ENTREGADO"));
    }

    @Test
    void rechazaEstadosDesconocidos() {
        assertThrows(EstadoInvalidoException.class, () -> EstadoEnvio.desde("perdido"));
        assertThrows(EstadoInvalidoException.class, () -> EstadoEnvio.desde(" "));
    }

    @Test
    void sigueElOrdenDeLosSeisEstados() {
        assertEquals(6, EstadoEnvio.values().length);
        assertEquals(EstadoEnvio.EN_SEDE, EstadoEnvio.RECOGIDO.siguiente().orElseThrow());
        assertTrue(EstadoEnvio.ENTREGADO.siguiente().isEmpty());
    }
}
