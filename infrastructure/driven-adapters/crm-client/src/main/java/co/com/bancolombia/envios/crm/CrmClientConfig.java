package co.com.bancolombia.envios.crm;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

@Configuration
public class CrmClientConfig {

    @Bean
    public WebClient crmWebClient(CrmProperties props) {
        // El pool limita a 25 las conexiones simultaneas, que es el maximo que acepta el CRM.
        ConnectionProvider pool = ConnectionProvider.builder("crm").maxConnections(props.maxConexiones()).build();
        HttpClient http = HttpClient.create(pool).responseTimeout(props.timeout());
        return WebClient.builder()
                .baseUrl(props.baseUrl())
                .clientConnector(new ReactorClientHttpConnector(http))
                .build();
    }
}
