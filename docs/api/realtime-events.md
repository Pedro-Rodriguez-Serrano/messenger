# Contrato de tiempo real (WebSocket)

Versión 1. Este documento es el contrato del canal en vivo, igual que `openapi.yaml` lo es del REST.
Front, backend (Java, C#...) y cualquier cliente futuro dependen de este documento, no unos de otros.

## 1. Principios

- **El servidor guarda primero y retransmite después.** Un mensaje nunca llega a su destinatario sin haberse guardado.
- **El WebSocket es un transporte más.** Las reglas de negocio (quién puede escribir, límites, idempotencia) son las mismas que en REST. El gateway solo traduce.
- **Entrega al menos una vez, sin duplicados visibles.** El cliente descarta lo que ya tiene (por `message.id`) y reenvía con el mismo `clientId`.
- **Lo persistente se recupera por `seq`.** Tras cualquier corte, el cliente pide lo que le falta.
- **Lo efímero no se guarda** (escribiendo, presencia, zumbido). Se reservan nombres, pero no se implementan todavía.

## 2. Conexión

1. El cliente pide un ticket por REST con su token normal:
   `POST /api/v1/realtime/tickets` → `{ "ticket": "...", "expiresIn": 30 }`
2. Abre el WebSocket: `ws://localhost:8080/ws?ticket=<ticket>` (en producción, `wss://`).
3. El servidor valida el ticket **en el handshake**. Si no vale, rechaza la conexión.

Reglas del ticket:

- Un solo uso y caduca a los 30 segundos. Se guarda en memoria del servidor.
- Va en la URL porque los navegadores no permiten cabeceras en un WebSocket. Por eso es de un solo uso: una vez consumido, un ticket filtrado en un log no sirve.

Reglas de la conexión:

- **Un usuario puede tener varias conexiones** (varias pestañas o dispositivos), hasta 5. La sexta cierra la más antigua.
- **La autenticación se comprueba solo al abrir.** Si el token de acceso caduca con la conexión abierta, esta sigue viva. Para reconectar hace falta un ticket nuevo, y para eso un token válido.

### Códigos de cierre

| Código | Significado | Qué hace el cliente |
|---|---|---|
| 1000 | Cierre normal | Nada |
| 4401 | Ticket inválido, caducado o ya usado | Pedir token nuevo; si da 401, ir al login |
| 4408 | Inactividad (sin `ping` en 60 s) | Reconectar |
| 4409 | Sustituida por una conexión más nueva (límite de 5) | No reconectar automáticamente |
| 4429 | Demasiados errores o mensajes | Reconectar con espera larga |
| 1011 | Error interno | Reconectar con retroceso exponencial |

## 3. Formato de los mensajes

Todo mensaje es JSON de texto, con este sobre:

```json
{
  "v": 1,
  "type": "message.send",
  "id": "c1f0b7e2-...",
  "data": { }
}
```

| Campo | Obligatorio | Descripción |
|---|---|---|
| `v` | sí | Versión del protocolo. Ahora, `1` |
| `type` | sí | Nombre del evento, en formato `dominio.accion` |
| `id` | solo en peticiones del cliente | UUID que elige el cliente. La respuesta lo devuelve en `replyTo` |
| `replyTo` | solo en respuestas | El `id` de la petición a la que responde |
| `data` | sí | Carga del evento (puede ser `{}`) |

Reglas:

- Un `type` desconocido del cliente al servidor recibe un `error` con código `UNKNOWN_TYPE`.
- Un cliente debe **ignorar** los `type` desconocidos que reciba del servidor, para poder añadir eventos sin romper versiones antiguas.
- Tamaño máximo de un mensaje: 8 KB.
- Los nombres de campos son iguales que en el REST (`conversationId`, `clientId`, `seq`...) y los objetos `Message` y `Conversation` son **los mismos esquemas** de `openapi.yaml`.

## 4. Eventos del cliente al servidor

### `message.send`

Envía un mensaje de texto. Equivale a `POST /conversations/{id}/messages`.

```json
{
  "v": 1,
  "type": "message.send",
  "id": "9a3f...",
  "data": {
    "conversationId": "uuid",
    "clientId": "uuid",
    "content": "Hola Pepe"
  }
}
```

- `clientId` lo genera el cliente **antes** de enviar. Un reintento usa el mismo.
- `content`: de 1 a 2000 caracteres.
- Respuesta: `message.ack` o `error`.

### `sync.request`

Pide lo que el cliente se perdió. Se envía al conectar y reconectar.

```json
{
  "v": 1,
  "type": "sync.request",
  "id": "5b21...",
  "data": {
    "conversations": [
      { "conversationId": "uuid", "afterSeq": 41 }
    ]
  }
}
```

- `afterSeq` es el mayor `seq` que el cliente conoce de esa conversación (0 si ninguno).
- Máximo 50 conversaciones por petición.
- Respuesta: `sync.response`. Si en una conversación `hasMore` es `true`, el cliente repite la petición con el último `seq` recibido.

### `ping`

Latido, cada 25 segundos. Los navegadores no pueden enviar tramas ping del protocolo, así que se hace a nivel de aplicación.

```json
{ "v": 1, "type": "ping", "id": "uuid", "data": {} }
```

Respuesta: `pong`.

## 5. Eventos del servidor al cliente

### `message.ack`

Confirma al **emisor** que su mensaje está guardado.

```json
{
  "v": 1,
  "type": "message.ack",
  "replyTo": "9a3f...",
  "data": {
    "duplicate": false,
    "message": { "id": "uuid", "conversationId": "uuid", "seq": 42,
                 "senderId": "uuid", "type": "text", "content": "Hola Pepe",
                 "clientId": "uuid", "createdAt": "2026-11-20T10:15:00Z" }
  }
}
```

- `message` lleva el `id`, el `seq` y la hora **asignados por el servidor**.
- `duplicate: true` indica que ese `clientId` ya estaba guardado: se devuelve el mensaje original sin guardar nada de nuevo ni retransmitirlo.
- Hasta recibir el ack, el cliente muestra el mensaje como "enviando".

### `message.new`

Un mensaje nuevo en una conversación. Se envía a **todas las conexiones de todos los participantes, salvo la conexión que lo envió** (esa recibe `message.ack`). Así las demás pestañas del propio emisor también lo ven.

```json
{
  "v": 1,
  "type": "message.new",
  "data": {
    "message": { "id": "uuid", "conversationId": "uuid", "seq": 42, "...": "..." }
  }
}
```

El cliente descarta el mensaje si ya tiene ese `id`. Si el `seq` salta (tiene el 40 y recibe el 43), hay un hueco: pide `sync.request` con `afterSeq: 40`.

### `conversation.new`

Alguien abrió una conversación contigo. Sin esto, tu cliente no sabría que existe hasta recargar.

```json
{
  "v": 1,
  "type": "conversation.new",
  "data": { "conversation": { "id": "uuid", "type": "direct", "participants": [], "createdAt": "..." } }
}
```

`conversation` es el esquema `Conversation` de `openapi.yaml`.

### `sync.response`

```json
{
  "v": 1,
  "type": "sync.response",
  "replyTo": "5b21...",
  "data": {
    "conversations": [
      { "conversationId": "uuid", "messages": [], "hasMore": false }
    ]
  }
}
```

- `messages` va en orden ascendente por `seq`, máximo 100 por conversación.
- Una conversación a la que el usuario ya no pertenece o que no existe se omite sin error.

### `pong`

Respuesta a `ping`, con `replyTo`.

### `error`

```json
{
  "v": 1,
  "type": "error",
  "replyTo": "9a3f...",
  "data": { "code": "FORBIDDEN", "message": "No eres participante de esta conversación" }
}
```

`replyTo` aparece solo cuando el error responde a una petición concreta.

| `code` | Cuándo | Equivalente HTTP |
|---|---|---|
| `INVALID` | Datos mal formados o fuera de límites | 400 |
| `UNKNOWN_TYPE` | `type` desconocido | 400 |
| `FORBIDDEN` | No participas en la conversación | 403 |
| `NOT_FOUND` | La conversación no existe | 404 |
| `CONFLICT` | `clientId` reutilizado en otra conversación | 409 |
| `RATE_LIMITED` | Demasiados mensajes | 429 |
| `INTERNAL` | Fallo del servidor | 500 |

## 6. Flujos

### Enviar un mensaje

```mermaid
sequenceDiagram
    participant A as Ana (cliente)
    participant S as Servidor
    participant DB as PostgreSQL
    participant P as Pepe (cliente)
    A->>S: message.send {clientId, content} (id=X)
    S->>S: valida participante y límites
    S->>DB: guarda (asigna seq y hora)
    DB-->>S: ok
    S-->>A: message.ack (replyTo=X, seq=42)
    S-->>P: message.new {seq=42}
    Note over S,P: El push se hace DESPUÉS de confirmar la transacción
```

### Reintento tras un corte

```mermaid
sequenceDiagram
    participant A as Ana (cliente)
    participant S as Servidor
    A->>S: message.send {clientId=C}
    S->>S: guarda el mensaje
    Note over A,S: la conexión se corta antes del ack
    A->>S: (reconecta) message.send {clientId=C}
    S-->>A: message.ack {duplicate: true, seq=42}
    Note over S: no se guarda ni se retransmite otra vez
```

### Conexión y reconexión

```mermaid
sequenceDiagram
    participant C as Cliente
    participant S as Servidor
    C->>S: POST /realtime/tickets (Bearer)
    S-->>C: {ticket}
    C->>S: WebSocket /ws?ticket=...
    S-->>C: conexión abierta
    C->>S: GET /conversations (por si hay chats nuevos)
    C->>S: sync.request {afterSeq por conversación}
    S-->>C: sync.response {mensajes perdidos}
    C->>S: reenvía los message.send sin ack (mismo clientId)
    loop cada 25 s
        C->>S: ping
        S-->>C: pong
    end
```

## 7. Comportamiento del cliente

- **Reconexión con retroceso exponencial:** 1 s, 2 s, 4 s... hasta 30 s, con variación aleatoria. Se reinicia al conectar bien.
- **Al abrir:** refrescar la lista de conversaciones por REST, enviar `sync.request`, y reenviar los mensajes pendientes con su mismo `clientId`.
- **Mientras haya conexión**, el sondeo por REST se detiene. Sin conexión, el cliente puede seguir usando REST.
- **Orden de mensajes:** por `seq`, nunca por hora del reloj.

## 8. Límites

| Límite | Valor |
|---|---|
| Conexiones por usuario | 5 |
| Tamaño de un mensaje de protocolo | 8 KB |
| Texto de un mensaje | 2000 caracteres |
| `message.send` por usuario | 20 cada 10 segundos |
| Conversaciones por `sync.request` | 50 |
| Mensajes por conversación en `sync.response` | 100 |
| Inactividad antes de cerrar | 60 segundos |
| Vida de un ticket | 30 segundos, un solo uso |

## 9. Cómo encaja en los módulos del backend

- **`realtime`** gestiona conexiones y traduce eventos. No tiene reglas de negocio: llama a la API pública de `conversations`.
- **`conversations`** guarda el mensaje y, **cuando la transacción se ha confirmado**, publica un evento interno público `MessageSaved`. `realtime` lo escucha y lo empuja a los participantes. `conversations` no sabe que `realtime` existe.
- **`identity`** expone una forma de verificar identidades que `realtime` usa para emitir y consumir tickets.
- **Limitación conocida:** las conexiones y los tickets viven en memoria de **una sola instancia**. Para escalar a varias instancias haría falta un broker (Redis pub/sub). Se documenta como decisión futura.

## 10. Eventos reservados (aún sin implementar)

Se reservan los nombres para que añadirlos no rompa nada. Todos son efímeros: no se guardan.

| Evento | Dirección | Para qué |
|---|---|---|
| `typing.start` / `typing.stop` | cliente → servidor | "Está escribiendo". Como mucho cada 3 s |
| `typing` | servidor → cliente | Aviso al otro participante. Se apaga solo a los 5 s |
| `read.update` | cliente → servidor | "He leído hasta el `seq` N" (persistente, actualiza `last_read_seq`) |
| `read` | servidor → cliente | El otro ha leído hasta N |
| `presence.update` | cliente → servidor | Cambia mi estado (conectado, ocupado, ausente) |
| `presence` | servidor → cliente | Estado de un contacto |
| `buzz.send` / `buzz` | ambos | Zumbido, con límite de frecuencia |