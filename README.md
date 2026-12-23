# envios-api

Servicio backend de seguimiento de envíos de Cordela (Colombia, Chile y Ecuador). Registra cada cambio de estado
(Recogido → En sede → En despacho → Pendiente envio → En camino → Entregado), lo publica por Kafka y lo sincroniza con el
CRM en orden y por lotes. Especificación: `spec-first-envios-api.md`. Guía de desarrollo: `CLAUDE.md`.

## Ejecutar en local (un solo comando)

Requisitos: Docker con Compose. No hace falta tener Java ni Gradle instalados.

```bash
docker compose up --build
```

La primera vez tarda unos minutos (descarga imágenes y compila). Cuando veas `Jobs iniciados` y
`Consumidor Kafka iniciado` en los logs, la API está lista en **http://localhost:8080**.
Para apagar todo: `docker compose down` (agrega `-v` si quieres borrar los datos).

| Servicio | Qué es | Puerto |
|---|---|---|
| `envios-api` | La aplicación (incluye el CRM simulado en `/mock-crm`) | 8080 |
| `postgres` | Base de datos | 5432 (usuario/clave/base: `envios`) |
| `kafka` | Apache Kafka (stand-in local de Amazon MSK) | interno |
| `localstack` | S3 simulado, bucket `envios-cordela` | 4566 |

> **Sobre MSK:** Amazon MSK es Kafka administrado y no se puede ejecutar en un contenedor. Localmente se usa Apache Kafka,
> que habla el mismo protocolo. Para apuntar a MSK solo se cambia `KAFKA_BOOTSTRAP_SERVERS` y se activa el perfil
> `msk` (SASL/IAM, ya configurado en `application.yaml`). Los topics deben existir (`envios-estados`, `envios-estados-dlq`).

## Probar el flujo

Los ejemplos usan `curl` (en Windows, Git Bash o PowerShell con `curl.exe`).

```bash
# 1. Registrar los 6 estados de un envío
for e in "Recogido" "En sede" "En despacho" "Pendiente envio" "En camino" "Entregado"; do
  curl -s -o /dev/null -w "$e -> %{http_code}\n" -X POST localhost:8080/api/envios/GUIA-1/estados \
    -H 'Content-Type: application/json' -d "{\"estado\":\"$e\",\"fechaHora\":\"2026-01-10T10:00:00Z\"}"
done

# 2. Consultar estado actual (incluye el x-sello-guayacan del CRM) e historial en orden
curl localhost:8080/api/envios/GUIA-1
curl localhost:8080/api/envios/GUIA-1/historial

# 3. Repetir un cambio -> 409 CAMBIO_DUPLICADO (no se guarda dos veces)
curl -i -X POST localhost:8080/api/envios/GUIA-1/estados -H 'Content-Type: application/json' \
  -d '{"estado":"Entregado","fechaHora":"2026-01-10T10:00:00Z"}'

# 4. Ver lo que recibió el CRM simulado (pasa por Postgres -> outbox -> Kafka -> consumidor -> CRM)
curl localhost:8080/mock-crm/estadisticas
```

### Carga de CSV (aliados)

```bash
# En Git Bash de Windows antepón MSYS_NO_PATHCONV=1 para que no cambie la ruta /sample
docker compose exec localstack awslocal s3 cp /sample/envios-ejemplo.csv s3://envios-cordela/entrada/envios-ejemplo.csv
docker compose logs -f envios-api      # en ~10 s: "CSV ...: leidas=10 cargadas=6 duplicadas=1 rechazadas=3"
```

El CSV usa el encabezado `guia,estado,fechaHora`. Las filas con error se apartan en el reporte y el resto continúa;
subir el mismo archivo otra vez no crea envíos repetidos (todo queda como *duplicadas*). El archivo pasa a
`procesados/` (o `rechazados/` si el encabezado es inválido). Ejemplo en `docker/sample/envios-ejemplo.csv`.

### Simular la caída del CRM (reintentos, DLQ y reenvío)

```bash
curl -X POST localhost:8080/mock-crm/modo/caido          # el CRM responde 503
# registra un cambio en un envío nuevo (la API sigue funcionando)
curl -s -X POST localhost:8080/api/envios/GUIA-2/estados -H 'Content-Type: application/json' \
  -d '{"estado":"Recogido","fechaHora":"2026-01-10T10:00:00Z"}'
# ~30 s después (5 reintentos con espera creciente) aparece "ALERTA ... DLQ" en los logs
curl localhost:8080/api/envios/GUIA-2                    # "bloqueado": true -> los siguientes estados quedan retenidos
curl -X POST localhost:8080/mock-crm/modo/ok             # el CRM vuelve
curl -X POST localhost:8080/api/operaciones/envios/GUIA-2/reenvio   # Operaciones reenvía en orden
```

## API

| Método y ruta | Descripción |
|---|---|
| `POST /api/envios/{guia}/estados` | Registra un cambio. Cuerpo: `{"estado":"En sede","fechaHora":"2026-01-10T10:00:00Z"}`. 201 / 400 / 409 / 422 |
| `GET /api/envios/{guia}` | Estado actual, sello del CRM y si está bloqueado. 200 / 404 |
| `GET /api/envios/{guia}/historial` | Historial ordenado con fecha y hora. 200 / 404 |
| `POST /api/operaciones/envios/{guia}/reenvio` | Desbloquea y reenvía al CRM los cambios retenidos o fallidos |
| `/mock-crm/*` | CRM simulado (solo perfil `local`) |

Errores: `{"codigo":"...","mensaje":"...","fecha":"..."}`. Reglas: un envío nuevo empieza en *Recogido*; cada estado debe ser
el siguiente al actual (si no, 422); repetir uno ya registrado es 409.

## Cómo garantiza orden, reintentos y cero duplicados

- **Sin pérdidas:** el estado, su historial y el evento del *outbox* se guardan en una sola transacción de PostgreSQL.
- **Orden:** el publicador lee el outbox por secuencia y publica en Kafka con la guía como clave de partición; si Kafka falla se detiene y reintenta sin saltarse eventos.
- **Duplicados:** clave única `(guia, estado)` en el historial, `event_id` único en el outbox, cambios concurrentes protegidos por actualización condicional, y el consumidor ignora lo que el CRM ya confirmó. Queda el riesgo conocido de reenvío si se pierde una respuesta del CRM.
- **Reintentos:** espera creciente (1 s, 2 s, 4 s… hasta 5 reintentos) solo ante fallos del CRM; si se agotan, el cambio va a la DLQ (`envios-estados-dlq`), se alerta en logs y se retienen los siguientes estados de ese envío.
- **Límites del CRM:** lotes de máximo 200 registros, 25 conexiones simultáneas y 100.000 llamadas por día (si se agota el cupo, los cambios quedan retenidos hasta el reenvío).

## Pruebas

```bash
./gradlew test        # unitarias + integración (la de integración necesita Docker para levantar PostgreSQL)
```

- **Unitarias** (`domain/usecase`, `s3-storage`): reglas de transición, duplicados, lotes, reintentos, DLQ, bloqueo, CSV, lectura en streaming.
- **Integración** (`applications/app-service/.../EnviosApiIntegrationTest`): API real + PostgreSQL real (Testcontainers) + CRM simulado por HTTP; cubre los 6 estados, duplicados, concurrencia, errores, caída del CRM, DLQ y reenvío. Kafka se reemplaza por un doble en memoria.
- `ArchitectureTest` valida las reglas de arquitectura del proyecto.

## Estructura

```
domain/model              entidades, estados, errores de dominio y puertos (gateways)
domain/usecase            casos de uso (sin dependencias de Spring ni de infraestructura)
infrastructure/driven-adapters/
  r2dbc-postgresql        repositorios R2DBC + schema.sql (envio, historial_estado, outbox)
  kafka-msk               productor Kafka/MSK (eventos y DLQ)
  crm-client              cliente REST del CRM (WebClient)
  s3-storage              lectura de CSV desde S3 en streaming
infrastructure/entry-points/
  reactive-web            API REST, manejo de errores y CRM simulado
  kafka-consumer          consumidor Kafka -> CRM por lotes
  jobs                    publicador del outbox y sondeo de CSV
applications/app-service  arranque, configuración y application.yaml
```

## Simplificaciones locales (frente a AWS)

- EventBridge + AWS Batch se sustituyen por un sondeo del bucket cada 10 s dentro de la misma app.
- El CRM es simulado y vive dentro de la app (perfil `local`).
- Istio (mTLS) y los Secrets de Kubernetes no aplican en local; el token del CRM se lee de la variable `CRM_TOKEN`.
