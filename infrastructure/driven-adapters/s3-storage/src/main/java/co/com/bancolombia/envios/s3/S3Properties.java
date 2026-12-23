package co.com.bancolombia.envios.s3;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bucket donde los aliados dejan los CSV. {@code endpoint} solo se define en local (LocalStack). */
@ConfigurationProperties(prefix = "adapters.s3")
public record S3Properties(String endpoint, String region, String bucket, String prefijoEntrada,
                           String prefijoProcesados, String prefijoRechazados) {

    public S3Properties {
        region = region == null ? "us-east-1" : region;
        bucket = bucket == null ? "envios-cordela" : bucket;
        prefijoEntrada = prefijoEntrada == null ? "entrada/" : prefijoEntrada;
        prefijoProcesados = prefijoProcesados == null ? "procesados/" : prefijoProcesados;
        prefijoRechazados = prefijoRechazados == null ? "rechazados/" : prefijoRechazados;
    }
}
