package co.com.bancolombia.envios.config;

import co.com.bancolombia.envios.model.envio.PoliticaCargaCsv;
import co.com.bancolombia.envios.model.envio.PoliticaEnvioCrm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Parametros de negocio que los casos de uso reciben como objetos de dominio (el dominio no conoce Spring). */
@Configuration
public class PoliticasConfig {

    @Bean
    public PoliticaEnvioCrm politicaEnvioCrm(
            @Value("${app.crm.max-lote:200}") int maxLote,
            @Value("${app.crm.max-reintentos:5}") int maxReintentos,
            @Value("${app.crm.espera-inicial:1s}") Duration esperaInicial) {
        return new PoliticaEnvioCrm(maxLote, maxReintentos, esperaInicial);
    }

    @Bean
    public PoliticaCargaCsv politicaCargaCsv(@Value("${app.csv.tamano-lote:500}") int tamanoLote) {
        return new PoliticaCargaCsv(tamanoLote);
    }
}
