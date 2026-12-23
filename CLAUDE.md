# CLAUDE.md — envios-api

Guía para trabajar en este repositorio. La fuente de verdad funcional es `spec-first-envios-api.md`; si algo aquí la contradice, manda la spec.

## 1. Visión del producto

Servicio backend de seguimiento de envíos para los asesores de servicio al cliente de **Cordela** (Colombia, Chile y Ecuador). Captura cada cambio de estado de un envío y lo sincroniza con el CRM en la nube (administrado por otro equipo, integración REST) sin demoras ni pérdidas, para que los asesores vean en un solo lugar el estado actualizado y respondan con rapidez y certeza.

- Estados del envío (6): **Recogido → En sede → En despacho → Pendiente envío → En camino → Entregado**.
- Capacidad objetivo: 36.000 envíos y 216.000 cambios de estado al día (triple del volumen actual de ~12.000 envíos/día).

## 2. Stack

- **Java 25** (`javaVersion=25` en `gradle.properties`)
- **Spring Boot + Spring WebFlux** (programación reactiva con Project Reactor: `Mono`/`Flux`)
- **PostgreSQL con R2DBC** (driver reactivo; nada de JDBC/JPA bloqueante)
- **Kafka (Amazon MSK)** para eventos, particionado por `envioId`
- **Gradle** con el plugin Bancolombia Clean Architecture (`co.com.bancolombia.cleanArchitecture` 5.5.1), Lombok, Sonar y Pitest
- Paquete base: `co.com.bancolombia.envios`
- Despliegue: EKS (Kubernetes) + Istio (mTLS `STRICT`); archivos con S3 → EventBridge → AWS Batch (Fargate)

## 3. Arquitectura hexagonal (reglas obligatorias)

El dominio se separa de la infraestructura. Las dependencias siempre apuntan **hacia el dominio**.

```
applications/
  app-service/            # Composición: MainApplication, config, wiring de beans (UseCasesConfig)
domain/
  model/                  # Entidades, value objects, enums y puertos (gateways/interfaces)
  usecase/                # Casos de uso: lógica de aplicación que orquesta modelo y gateways
infrastructure/
  driven-adapters/        # Salida: implementan los gateways (r2dbc-postgresql, kafka, cliente CRM, S3)
  entry-points/           # Entrada: API REST reactiva, consumidores Kafka
```

Reglas:

1. `domain/model` y `domain/usecase` **no dependen** de Spring, R2DBC, Kafka, Jackson ni de ninguna librería de infraestructura. Solo Java, Lombok y Reactor (`Mono`/`Flux` como tipo de retorno de los puertos).
2. Los **puertos** (gateways) se definen como interfaces en `domain/model`; los **adaptadores** en `infrastructure/*` los implementan.
3. Los casos de uso se registran como beans desde `applications/app-service` (`UseCasesConfig`), no con anotaciones de Spring en el dominio.
4. Los entry points y driven adapters **nunca** se llaman entre sí; solo hablan con el dominio.
5. Mapear siempre entre el modelo de dominio y las entidades/DTOs de cada adaptador (ni entidades R2DBC ni DTOs REST salen de su capa).
6. Módulos nuevos: generarlos con las tareas del plugin (`./gradlew gm` modelo, `./gradlew guc` caso de uso, `./gradlew gda --type <tipo>` driven adapter, `./gradlew gep --type <tipo>` entry point) en lugar de crearlos a mano.

## 4. Reglas de programación reactiva

- Prohibido bloquear (`block()`, `Thread.sleep`, I/O bloqueante) en hilos de Netty/Reactor.
- Todo flujo devuelve `Mono`/`Flux`; no capturar el resultado con `subscribe()` dentro de la lógica de negocio.
- Manejo de errores con operadores (`onErrorResume`, `retryWhen` con backoff exponencial), no con `try/catch` sobre flujos.
- Respetar el *backpressure* en el procesamiento de archivos (streaming, nunca cargar un CSV completo en memoria).
- Usar transacciones reactivas (`TransactionalOperator`) donde se requiera atomicidad.

## 5. Reglas de negocio y no funcionales clave

- **Registrar cambio de estado** (REST): recibe `envioId`, nuevo estado y fecha/hora. Guarda el estado **y** el evento en la tabla *outbox* en **una sola transacción** PostgreSQL (patrón Transactional Outbox).
- **Publicador outbox**: lee pendientes por R2DBC y publica a Kafka **en orden por envío** (clave de partición = `envioId`).
- **Consumidor → CRM**: envía los cambios **en orden y por lotes**; reintenta con espera creciente; no reenvía lo ya confirmado; guarda el encabezado `x-sello-guayacan` de la respuesta junto al envío.
- **Límites del CRM** (no modificables): máx. **100.000 llamadas/día**, **25 simultáneas**, **200 registros por llamada**. Si se alcanza el límite diario, los cambios quedan en cola hasta que haya cupo.
- **Reintentos agotados**: el evento va a la **DLQ** (tema en MSK), se alerta y se **retienen los estados siguientes de ese envío** para preservar el orden.
- **Confiabilidad**: ningún cambio registrado se pierde; orden garantizado por envío; evitar duplicados (queda el riesgo de reenvío si se pierde una respuesta del CRM → diseñar para idempotencia).
- **Disponibilidad**: una caída del CRM **no** detiene la API ni reinicia sus pods (los cambios quedan pendientes).
- **Consulta**: por ID o número de guía; estado actual e historial ordenado, con fecha/hora y sin duplicados.
- **Carga de CSV** (>1 GB): lectura en streaming desde S3, inserción por lotes con sus eventos en outbox, reanudación desde el último lote confirmado, reporte de filas cargadas/rechazadas, y una **clave única** que impida envíos duplicados al re-subir el archivo.
- **Seguridad**: mTLS `STRICT` con Istio, autorización entre servicios y credenciales del CRM en un **Secret de Kubernetes** (nunca en ConfigMap ni en el repositorio).

## 6. Fuera de alcance (no hacer)

- Modificar el CRM o ampliar sus límites (el CRM es **simulado** en este proyecto).
- Construir pantallas nuevas para los asesores.
- Migrar o rediseñar los 14 microservicios existentes.
- Cambiar la conciliación nocturna ni los reportes de Glue.
- Notificaciones al cliente final y rastreo por GPS.
- Crear otro microservicio: solo se usa **1 `eventos-api`** adicional según la spec.

## 7. Calidad y pruebas

- Pruebas **unitarias** (casos de uso con `StepVerifier`), de **integración** (adaptadores R2DBC/Kafka, p. ej. con Testcontainers) y de **contrato** para la integración con el CRM.
- Mutation testing con Pitest y análisis con Sonar ya están configurados en `build.gradle`.
- Todo caso de uso nuevo debe llevar su prueba unitaria; todo adaptador, su prueba de integración.

## 8. Comandos

```bash
./gradlew build              # compilar y ejecutar pruebas
./gradlew test               # solo pruebas
./gradlew bootRun            # levantar la aplicación (applications/app-service)
./gradlew pitest             # mutation testing
./gradlew validateStructure  # validar que la estructura respeta la arquitectura limpia
```

(En Windows usar `gradlew.bat` si `./gradlew` no está disponible.)

## 9. Convenciones

- Código y nombres de clases en inglés o español de forma consistente con lo ya existente; la documentación y los mensajes de negocio, en español.
- Lombok habilitado (`lombok.config`); preferir `@Builder`, `@Value`/`record` para inmutabilidad en el dominio.
- No hacer commit de secretos, `.gradle/`, `.idea/` ni artefactos de build.
- Antes de implementar una funcionalidad, confirmar en `spec-first-envios-api.md` que está dentro del alcance.

## 10. Estado de la implementación y ejecución local

Implementado según la spec: registro de estados con outbox transaccional, publicación a Kafka/MSK, consumidor → CRM por lotes con
reintentos/DLQ/bloqueo por envío, consulta de estado e historial, reenvío de Operaciones y carga de CSV desde S3.
Módulos en `domain/*`, `infrastructure/driven-adapters/{r2dbc-postgresql,kafka-msk,crm-client,s3-storage}` e
`infrastructure/entry-points/{reactive-web,kafka-consumer,jobs}`. Ver `README.md` para el detalle.

- Levantar todo en local: `docker compose up --build` (API en `localhost:8080`; CRM simulado en `/mock-crm`, perfil `local`).
- Pruebas: `./gradlew test` (la de integración usa Testcontainers y necesita Docker).
- Kafka local es Apache Kafka (MSK no corre en contenedor); en AWS se usa el perfil `msk` (SASL/IAM).
- Los `@PathVariable`/`@RequestParam` llevan nombre explícito porque el compilador no usa `-parameters`.
- Las pruebas corren con BlockHound (lo agrega el plugin): cualquier I/O bloqueante en hilos reactivos las rompe.
- Regla de `ArchitectureTest`: las clases `*UseCase` solo pueden tener campos `final`.
