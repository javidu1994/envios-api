package co.com.bancolombia.envios.crm;

import java.time.Clock;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

/** Cuenta las llamadas del dia (por instancia) para respetar el limite diario del CRM. */
class CupoDiario {

    private final long limite;
    private final Clock reloj;
    private final AtomicLong usadas = new AtomicLong();
    private volatile LocalDate dia;

    CupoDiario(long limite, Clock reloj) {
        this.limite = limite;
        this.reloj = reloj;
        this.dia = LocalDate.now(reloj);
    }

    synchronized boolean tomar() {
        LocalDate hoy = LocalDate.now(reloj);
        if (!hoy.equals(dia)) {
            dia = hoy;
            usadas.set(0);
        }
        if (usadas.get() >= limite) {
            return false;
        }
        usadas.incrementAndGet();
        return true;
    }
}
