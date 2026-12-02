/**
 * Gateway de tiempo real (WebSocket). Sin reglas de negocio: traduce eventos a llamadas
 * de la API pública de conversations y presence, y empuja los resultados a los clientes.
 * Contrato: docs/api/realtime-events.md
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"conversations", "presence"})
package dev.pedro.messenger.realtime;