package co.com.bancolombia.envios.crm;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuracion del CRM. {@code token} viene de un Secret de Kubernetes (variable de entorno), nunca del ConfigMap.
 * Limites del CRM: 100.000 llamadas diarias y 25 simultaneas.
 */
@ConfigurationProperties(prefix = "adapters.crm")
public record CrmProperties(String baseUrl, String path, String token, Duration timeout,
                            Integer maxConexiones, Integer limiteDiario) {

    public CrmProperties {
        baseUrl = baseUrl == null ? "http://localhost:8080" : baseUrl;
        path = path == null ? "/mock-crm/estados" : path;
        timeout = timeout == null ? Duration.ofSeconds(10) : timeout;
        maxConexiones = maxConexiones == null ? 25 : maxConexiones;
        limiteDiario = limiteDiario == null ? 100_000 : limiteDiario;
    }
}
