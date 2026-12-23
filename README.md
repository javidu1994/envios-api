# Envios-API
Microservicio en Java 25 con Spring Boot y WebFlux, arquitectura Hexagonal que envía cambios de estado de un envío a un CRM simulado y maneja errores, reintentos y duplicados para una empresa que recoge y envía paquetes de tiendas en línea. 

# Ejecución local
Para ejecutarlo, se debe clonar el proyecto y dentro de la ruta raíz del proyecto ejecutar docker compose up --build con el daemon docker ejecutándose. El proyecto corre en la ruta http://localhost:8080.

# Para probarlo:

Registrar un estado (repite con los 6: Recogido, En sede, En despacho, Pendiente envio, En camino, Entregado)
curl -X POST localhost:8080/api/envios/GUIA-1/estados -H "Content-Type: application/json" -d "{\"estado\":\"Recogido\",\"fechaHora\":\"2026-01-10T10:00:00Z\"}"

# Errores, reintentos y duplicados

- Reintentos: al CRM se reintenta hasta 5 veces con espera creciente. Si se agotan, el cambio va a la cola de errores (DLQ), se alerta en logs y se retienen los estados siguientes de ese envío.
- Duplicados:
  - La base de datos tiene claves únicas.
  - Los cambios concurrentes están protegidos.
  - El consumidor ignora lo que el CRM ya confirmó.
  - Subir el mismo CSV dos veces no crea envíos repetidos.
- Errores de API: responden con códigos claros: 400, 404, 409 y 422.
