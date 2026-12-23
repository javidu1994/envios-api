# Especificacion envios-api

---

## Sección 1 — Visión del Producto

**Tu visión:**

Para los asesores de servicio al cliente de Cordela en Colombia, Chile y Ecuador, este servicio backend de seguimiento de envíos captura cada cambio de estado, desde “recogido” hasta “entregado”, y lo sincroniza con el CRM sin demoras ni pérdidas. Así encuentran en un solo lugar el estado actualizado de cada paquete, sin consultar varios sistemas y responden al cliente con rapidez y certeza.

---

## Sección 2 — Usuarios y Casos de Uso

**Tus usuarios:**

| Usuario | Descripción | Casos de uso |
|---|---|---|
| Principal | Asesor de servicio al cliente de Cordela en Colombia, Chile o Ecuador, que consulta los envíos en el CRM. | 1. Consultar el estado actual de un envío para informar al cliente dónde está su paquete. 2. Revisar el historial de estados de un envío, en orden y sin duplicados, para explicar su recorrido. 3. Permitir registrar un cambio de estado de un envio, ademas de hacer la llamada al CRM. |

---

## Sección 3 — Funcionalidades

**Tus funcionalidades:**

- El sistema permite registrar cada cambio de estado de un envío.
- El sistema hace el envío de los cambios al CRM, en orden y por lotes.
- El sistema hace reintentos ante fallos y evita reenviar lo ya confirmado.
- El usuario puede consultar en el CRM "en tiempo real" el estado actual y el historial de un envío.
- El sistema permite cargar archivos CSV grandes sin crear envíos duplicados.

**Input:**

- El usuario puede ingresar el ID o número de guía para consultar un envío.
- El sistema permite recibir cada cambio de estado con el ID del envío, el nuevo estado y la fecha y hora.
- El sistema permite recibir desde S3 los archivos CSV que dejan los aliados.
- El sistema permite recibir la respuesta del CRM con el encabezado x-sello-guayacan.

**Output:**

- El usuario puede ver en el CRM el estado actual del envío.
- El usuario puede ver el historial de estados en orden, con fecha y hora.
- El sistema hace el envío de los cambios de estado al CRM.
- El sistema hace el registro del x-sello-guayacan junto al envío.

**Estados:**

- Estados del envío: Recogido → En sede → En despacho → Pendiente envio → En camino → Entregado

**Fuera del alcance:**

- Modificar el CRM o ampliar sus límites.
- Construir pantallas nuevas para los asesores.
- Migrar o rediseñar los 14 microservicios.
- Cambiar la conciliación nocturna y los reportes de Glue.
- Notificaciones al cliente final y rastreo por GPS.
- Crear otro microservicio, debe solo usarse 1 eventos-api, el CRM es simulado.

---

## Sección 4 — Flujos de Usuario

**Tus flujos:**

**Flujo 1: consultar el estado o el historial (asesor)**

1. El cliente pregunta por su paquete y da el número de guía.
2. El asesor busca la guía en el CRM.
3. El CRM muestra el estado actual y el historial con fechas.
4. El asesor informa al cliente.

| Si falla | Qué pasa |
|---|---|
| La guía no existe | El asesor verifica el número. Si es correcto, lo escala a Operaciones. |
| El estado parece desactualizado | El asesor lo escala, y Operaciones revisa si hay cambios pendientes (flujo 3). |
| El CRM no responde | El asesor informa que no puede consultar y se compromete a devolver la respuesta. |

**Flujo 2: verificar una entrega reclamada (asesor)**

1. El asesor busca la guía.
2. Revisa si figura como “entregado” y en qué fecha y hora.
3. Informa al cliente.
4. Si el cliente no reconoce la entrega, abre un reclamo y lo escala.

Si el historial está incompleto, no confirma la entrega y lo escala a Operaciones.

**Flujo 3: gestionar cambios atrasados o fallidos (Operaciones)**

1. El sistema genera una alerta.
2. El integrante de Operaciones consulta los cambios pendientes y el error de cada uno.
3. Corrige la causa o la escala al equipo correspondiente.
4. Solicita el reenvío.
5. El sistema reenvía en orden y marca cada cambio como confirmado.

| Si falla | Qué pasa |
|---|---|
| El CRM está lento o caído | Los cambios quedan pendientes y se reintentan con espera creciente. La API sigue operando. |
| Se agotan los reintentos | El cambio va a la cola de errores, se alerta y se retienen los siguientes estados de ese envío. |
| Se alcanza el límite diario del CRM | Los cambios quedan en cola hasta que haya cupo. |

**Flujo 4: cargar un archivo (aliado)**

1. El aliado deja el CSV en S3.
2. El sistema inicia el procesamiento y valida el formato.
3. Carga las filas por lotes y registra el avance.
4. Genera un reporte de filas cargadas y rechazadas.

| Si falla | Qué pasa |
|---|---|
| El formato es inválido | Se rechaza el archivo y se informa el motivo. |
| Una fila tiene errores | Se aparta en el reporte y el resto continúa. |
| El proceso se interrumpe | Se reanuda desde el último lote confirmado, sin duplicar. |
| Se sube el mismo archivo otra vez | La clave única impide crear envíos repetidos. |

---

## Sección 5 — Arquitectura

**¿Qué es?** Componentes técnicos, tecnologías elegidas y cómo se conectan.

**Preguntas guía:**
- ¿Qué ve el usuario? (frontend) → ¿Qué tecnología uso?
- ¿Qué pasa en el servidor? (backend) → ¿Qué tecnología uso?
- ¿Necesito una base de datos? ¿Un servicio externo? ¿Una API de IA?
- ¿Cómo fluyen los datos desde el usuario hasta la respuesta?
- ¿Dónde se va a publicar? (deploy)

**Formato:**

| Componente | Tecnología | Función |
|---|---|---|
| Frontend | [ej: Next.js + React + Tailwind] | [qué hace] |
| Backend | [ej: API Route de Next.js] | [qué hace] |
| Base de datos | [ej: ninguna / Supabase / etc.] | [qué almacena] |
| Servicio externo | [ej: Anthropic SDK → Claude] | [qué procesa] |
| Deploy | [ej: Vercel] | [dónde se publica] |

**Flujo de datos:**
```
Usuario → [Frontend] → [Backend] → [Servicio externo] → [Backend] → [Frontend] → Usuario
```

**Ejemplo (AI Spec Builder):**

| Componente | Tecnología | Función |
|---|---|---|
| Frontend | Next.js 16 + React + Tailwind CSS | Interfaz del usuario (formulario + resultados) |
| Backend | API Route de Next.js (Node.js) | Recibe descripción, llama a Claude, devuelve spec |
| Base de datos | Ninguna | — |
| IA | Anthropic SDK → Claude | Genera la especificación técnica |
| Deploy | Vercel | Publicación automática desde GitHub |

```
Usuario → Next.js (React) → API Route → Claude (Anthropic SDK) → API Route → Next.js → Usuario
```

**Nota:** Si no sabes qué tecnologías elegir, completa las otras secciones primero y pídele a Claude que te recomiende un stack.

**Tu arquitectura:**

| Componente | Tecnología | Función y conexión |
|---|---|---|
| API de envíos | Spring Boot WebFlux en EKS | Recibe cambios por REST y guarda estado y evento en PostgreSQL en una transacción. Ejecuta con driver reactivo R2DBC. |
| Base de datos | PostgreSQL | Almacena envíos, estados, outbox y sellos del CRM. |
| Publicador outbox | Spring Boot | Lee por R2DBC los pendientes y los publica en Kafka, en orden por envío. |
| Bus de eventos | Amazon MSK (Kafka) | Recibe eventos particionados por `envioId` y los entrega al consumidor. |
| Cola de errores | Tema DLQ en MSK | Recibe del consumidor los eventos que agotaron sus reintentos. |
| Almacén de archivos | Amazon S3 | Recibe los CSV y emite un evento al cargarse. |
| Disparador | Amazon EventBridge | Lanza el trabajo de Batch cuando llega un archivo. |
| Procesador de archivos | AWS Batch en Fargate | Lee de S3 en streaming e inserta por lotes en PostgreSQL, con sus eventos en el outbox. |
| Secretos | Kubernetes | Entrega las credenciales del CRM al consumidor. |
| Seguridad de red | Istio | Cifra con mTLS `STRICT` y autoriza las llamadas entre servicios. |

**Flujo principal:** API → PostgreSQL → publicador → MSK → consumidor → CRM

**Flujo de archivos:** S3 → EventBridge → Batch → PostgreSQL → publicador

---

## Sección 6 — Requisitos No Funcionales

**Tus requisitos:**

Las metas marcadas como **propuesta** no vienen en el documento. Confírmalas con tu líder y compruébalas con pruebas de carga.

| Categoría | Requisito | Origen |
|---|---|---|
| Capacidad | Soportar 36.000 envíos y 216.000 cambios de estado al día. | Triple del volumen actual |
| Límites | Máximo 100.000 llamadas diarias, 25 simultáneas y 200 registros por llamada. | Documento |
| Confiabilidad | Ningún cambio registrado se pierde y los estados de un envío se entregan en orden. | Documento |
| Confiabilidad | Evitar duplicados. Queda el riesgo de reenvío si se pierde una respuesta del CRM. | Documento y limitación del CRM |
| Disponibilidad | Una caída del CRM no detiene la API ni reinicia sus pods. | Derivado del problema |
| Archivos | Procesar CSV de más de 1 GB completos y poder reintentarlos sin crear duplicados. | Documento |
| Seguridad | mTLS `STRICT`, autorización entre servicios y credenciales fuera del ConfigMap dentro de un secret de kubernetes. | Propuesta ante la auditoría |
| Calidad | Pruebas unitarias, de integración y de contrato para la integración con el CRM. | Documento (unitarias e integración) y propuesta (contrato) |

---

## Checklist final

Antes de empezar a construir, verifica:

- [x] **Visión** — ¿Cabe en 2 oraciones y es clara?
- [x] **Usuarios** — ¿Están descritos como personas reales con acciones concretas?
- [x] **Funcionalidades** — ¿Cada una empieza con "El usuario puede..." o "El sistema..."?
- [x] **Flujos** — ¿Tienen pasos numerados Y flujo de error?
- [x] **Arquitectura** — ¿Las tecnologías están elegidas y el flujo de datos es claro?
- [x] **Requisitos** — ¿Incluyen lo que está FUERA del alcance?

Si todos están marcados, tu spec está lista. Pásala a CLAUDE.md y empieza a construir.

---

*Recurso del curso "Construye con IA: De la Idea al Producto con Claude y Specs"*
