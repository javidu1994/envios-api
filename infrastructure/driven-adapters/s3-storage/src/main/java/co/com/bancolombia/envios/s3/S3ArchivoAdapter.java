package co.com.bancolombia.envios.s3;

import co.com.bancolombia.envios.model.gateways.ArchivoGateway;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.core.async.AsyncResponseTransformer;
import software.amazon.awssdk.services.s3.S3AsyncClient;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * Lee los CSV de S3 en streaming con el cliente asincrono: no se carga el archivo completo en memoria, asi que
 * soporta archivos de mas de 1 GB y respeta el backpressure del pipeline.
 */
@Component
public class S3ArchivoAdapter implements ArchivoGateway {

    private final S3AsyncClient s3;
    private final S3Properties props;

    public S3ArchivoAdapter(S3AsyncClient s3, S3Properties props) {
        this.s3 = s3;
        this.props = props;
    }

    @Override
    public Flux<String> listarPendientes() {
        return Flux.defer(() -> Flux.from(s3.listObjectsV2Paginator(ListObjectsV2Request.builder()
                                .bucket(props.bucket()).prefix(props.prefijoEntrada()).build()))
                        .concatMapIterable(pagina -> pagina.contents().stream().map(S3Object::key).toList()))
                .filter(clave -> clave.toLowerCase().endsWith(".csv"));
    }

    @Override
    public Flux<String> leerLineas(String clave) {
        return Mono.fromFuture(() -> s3.getObject(
                        GetObjectRequest.builder().bucket(props.bucket()).key(clave).build(),
                        AsyncResponseTransformer.toPublisher()))
                .flatMapMany(respuesta -> LectorLineas.aLineas(Flux.from(respuesta)));
    }

    @Override
    public Mono<Void> marcarProcesado(String clave) {
        return mover(clave, props.prefijoProcesados());
    }

    @Override
    public Mono<Void> marcarRechazado(String clave) {
        return mover(clave, props.prefijoRechazados());
    }

    private Mono<Void> mover(String clave, String prefijoDestino) {
        String nombre = clave.substring(clave.lastIndexOf('/') + 1);
        String destino = prefijoDestino + System.currentTimeMillis() + "-" + nombre;
        return Mono.fromFuture(() -> s3.copyObject(CopyObjectRequest.builder()
                        .sourceBucket(props.bucket()).sourceKey(clave)
                        .destinationBucket(props.bucket()).destinationKey(destino).build()))
                .then(Mono.fromFuture(() -> s3.deleteObject(
                        DeleteObjectRequest.builder().bucket(props.bucket()).key(clave).build())))
                .then();
    }
}
