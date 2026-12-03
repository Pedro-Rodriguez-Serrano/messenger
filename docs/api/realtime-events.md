# Contrato de tiempo real (WebSocket)

Versión 1. Este documento es el contrato del canal en vivo, igual que `openapi.yaml` lo es del REST.
Front, backend (Java, C#...) y cualquier cliente futuro dependen de este documento, no unos de otros.

## 1. Principios

- **El servidor guarda primero y retransmite después.** Un mensaje nunca llega a su destinatario sin haberse guardado.
- **El WebSocket es un transporte más.** Las reglas de negocio (quién puede escribir, límites, idempotencia) son las mismas que en REST. El gateway solo traduce.
- **Entrega al menos una vez, sin duplicados visibles.** El cliente descarta lo que ya tiene (por `message.id`) y reenvía con el mismo `clientId`.
- **Lo persistente se recupera por `seq`.** Tras cualquier corte, el cliente pide lo que le falta.
- **Lo efímero no se guarda** (escribiendo, presencia, zumbido).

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

### `read.update`

Marca la conversación como leída hasta un `seq`. Equivale a `POST /conversations/{id}/read`.

```json
{
  "v": 1,
  "type": "read.update",
  "id": "7c4e...",
  "data": { "conversationId": "uuid", "upToSeq": 42 }
}
```

- `upToSeq` debe estar entre 1 y el último `seq` de la conversación; si es mayor, `error` con `INVALID`.
- El puntero **nunca retrocede**. Enviar un valor menor o igual al actual es inofensivo (idempotente) y no genera eventos.
- Respuesta: `read.ack` o `error`.

### `presence.update`

Cambia el estado del usuario. Afecta al usuario, no a la conexión: lo ven todas sus pestañas.

```json
{
  "v": 1,
  "type": "presence.update",
  "id": "3d9a...",
  "data": { "status": "busy" }
}
```

- `status` es uno de `online`, `busy`, `away` o `invisible`. Cualquier otro valor da `error` con `INVALID`.
- Respuesta: `presence.ack` o `error`.

### `presence.sync`

Pide una foto del estado de tus amigos. Se usa tras añadir un amigo nuevo, que no recibiría tu estado hasta el siguiente cambio. `data` va vacío.

- Respuesta: `presence.snapshot`, con `replyTo`.

### `typing.start` y `typing.stop`

Avisan de que el usuario empieza o deja de escribir en una conversación.

```json
{
  "v": 1,
  "type": "typing.start",
  "data": { "conversationId": "uuid" }
}
```

- **No tienen respuesta**: son efímeros. Si no valen (conversación ajena, datos mal formados o demasiado frecuentes), se ignoran sin `error`.
- `typing.start` se envía como mucho cada 3 segundos mientras se teclea. El servidor descarta los que lleguen antes de 2 segundos del anterior para esa conversación.

### `buzz.send`

Envía un zumbido a la conversación.

```json
{
  "v": 1,
  "type": "buzz.send",
  "id": "5e1b...",
  "data": { "conversationId": "uuid" }
}
```

- Solo pueden enviarlo los participantes de la conversación.
- **Límite: un zumbido cada 10 segundos por usuario y conversación.** El exceso recibe `error` con `RATE_LIMITED`.
- Respuesta: `buzz.ack` o `error`.
- Si el otro no está conectado, el zumbido simplemente no llega a nadie: no se guarda ni se acumula.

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

Se envía a **todas las conexiones de todos los participantes**, incluidas las otras pestañas de quien abrió el chat. Quien lo abrió ya tiene la conversación en la respuesta REST, así que el cliente descarta la que ya conoce por `id`.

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

### `read.ack`

Confirma al emisor el valor efectivo de su puntero de lectura.

```json
{
  "v": 1,
  "type": "read.ack",
  "replyTo": "7c4e...",
  "data": { "conversationId": "uuid", "upToSeq": 42 }
}
```

`upToSeq` puede ser mayor que el enviado si el usuario ya había leído más.

### `read`

Alguien ha leído hasta un `seq`. Solo se envía si el puntero **avanzó**. Llega a todas las conexiones de todos los participantes, salvo la que envió `read.update`. Incluye las otras pestañas de quien leyó, para que sincronicen su contador de no leídos.

```json
{
  "v": 1,
  "type": "read",
  "data": { "conversationId": "uuid", "userId": "uuid", "upToSeq": 42 }
}
```

- Si `userId` es el propio usuario: el contador de no leídos de esa conversación baja a los mensajes posteriores a `upToSeq`.
- Si es otro participante: ese participante ha visto tus mensajes hasta `upToSeq`. Un mensaje tuyo está "visto" cuando su `seq` es menor o igual que el `lastReadSeq` del otro.

### `presence.snapshot`

Foto del estado de los amigos. Se envía **automáticamente al abrir la conexión** (sin `replyTo`) y como respuesta a `presence.sync`.

```json
{
  "v": 1,
  "type": "presence.snapshot",
  "data": {
    "own": "online",
    "presences": [ { "userId": "uuid", "status": "busy" } ]
  }
}
```

- `own` es el estado que el propio usuario eligió. Puede ser `invisible`.
- `presences` solo incluye amigos que no están `offline`. El que no aparece, está desconectado.

### `presence.ack`

Confirma al emisor de `presence.update` el estado aplicado.

```json
{ "v": 1, "type": "presence.ack", "replyTo": "3d9a...", "data": { "status": "busy" } }
```

### `presence`

Cambia el estado de alguien.

```json
{
  "v": 1,
  "type": "presence",
  "data": { "userId": "uuid", "status": "away" }
}
```

- `status` es uno de `online`, `busy`, `away` u `offline`.
- Recibes los cambios de **tus amigos**.
- Para tu **propio** `userId` (las demás pestañas del usuario) llega el estado que *elegiste*, incluido `invisible`. La regla es: el estado tal como lo ve quien lo recibe.

### `typing`

Alguien escribe en una conversación. Se envía a las conexiones de **los demás participantes**, nunca a quien escribe.

```json
{
  "v": 1,
  "type": "typing",
  "data": { "conversationId": "uuid", "userId": "uuid", "active": true }
}
```

- `active: false` llega con `typing.stop`.
- El cliente lo apaga solo si pasan 5 segundos sin otro `typing` activo, y cuando recibe un mensaje de ese usuario en esa conversación.

### `buzz.ack`

Confirma al emisor que el zumbido fue aceptado.

```json
{ "v": 1, "type": "buzz.ack", "replyTo": "5e1b...", "data": { "conversationId": "uuid" } }
```

### `buzz`

Alguien te ha enviado un zumbido. Se envía a todas las conexiones de los **demás** participantes, nunca al emisor. Es efímero: quien no esté conectado en ese momento no lo recibe nunca.

```json
{
  "v": 1,
  "type": "buzz",
  "data": { "conversationId": "uuid", "userId": "uuid" }
}
```

El cliente sacude la ventana del chat y añade una línea local ("Pepe te ha enviado un zumbido") que no se guarda y se pierde al recargar.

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

## 5b. Reglas de presencia

- **Estado elegido:** `online`, `busy`, `away` o `invisible`. **Estado visible para los demás:** `online`, `busy`, `away` u `offline`. Un usuario es `offline` si no tiene ninguna conexión abierta o si eligió `invisible`.
- **Varias pestañas:** el usuario está conectado si tiene al menos una conexión.
- **Estado inicial:** `online` en la primera conexión.
- **El estado elegido vive solo en memoria.** Si el usuario cierra todas sus conexiones y pasan 5 segundos, se olvida y la siguiente vez empieza en `online`. Persistirlo queda para una fase posterior.
- **Margen de 5 segundos antes de anunciar `offline`.** Una reconexión dentro de ese margen no produce ningún cambio, para evitar parpadeos.
- **Quién ve qué:** solo los amigos (contactos aceptados). Un amigo nuevo ve tu estado en el siguiente cambio, al reconectar o tras `presence.sync`.
- **Reinicio del servidor:** el estado se pierde, los clientes reconectan y se reanuncian solos.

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
- **"Está escribiendo":** `typing.start` como mucho cada 3 s mientras se teclea y `typing.stop` al enviar o vaciar el campo. Al recibir `typing`, se muestra el aviso y se apaga solo a los 5 s.
- **Presencia:** al abrir la conexión se recibe el `presence.snapshot`. Tras aceptar o recibir una amistad nueva, se pide `presence.sync`.
- **Zumbido:** el botón se desactiva 10 s tras enviar uno. Al recibir `buzz`, se sacude el chat (sin animación si el usuario pidió reducir el movimiento) y se añade una línea local. Un zumbido a una conversación que no está abierta se pierde.
- **Cuándo marcar como leído:** al abrir una conversación con la ventana visible, y cada vez que llega un mensaje a un chat abierto y visible. Se agrupa con un retardo corto (unos 300 ms) y se envía el mayor `seq` visto.

## 8. Límites

| Límite | Valor |
|---|---|
| Conexiones por usuario | 5 |
| Tamaño de un mensaje de protocolo | 8 KB |
| Texto de un mensaje | 2000 caracteres |
| `message.send` por usuario | 20 cada 10 segundos |
| Conversaciones por `sync.request` | 50 |
| Mensajes por conversación en `sync.response` | 100 |
| `typing.start` | 1 cada 2 segundos por usuario y conversación (el exceso se descarta en silencio) |
| `buzz.send` | 1 cada 10 segundos por usuario y conversación (el exceso recibe `RATE_LIMITED`) |
| Margen antes de anunciar `offline` | 5 segundos |
| Inactividad antes de cerrar | 60 segundos |
| Vida de un ticket | 30 segundos, un solo uso |

## 9. Cómo encaja en los módulos del backend

- **`realtime`** gestiona conexiones y traduce eventos. No tiene reglas de negocio: llama a la API pública de `conversations`.
- **`conversations`** guarda el mensaje y, **cuando la transacción se ha confirmado**, publica un evento interno público `MessageSaved`. `realtime` lo escucha y lo empuja a los participantes. `conversations` no sabe que `realtime` existe.
- **`identity`** no interviene en el WebSocket: el ticket se emite a partir del usuario que ya autenticó el token en `POST /api/v1/realtime/tickets`, y `realtime` solo guarda el id de usuario.
- **`presence`** guarda en memoria el estado de cada usuario y publica `PresenceChanged`. Pregunta a `contacts` quiénes son amigos. `realtime` lo llama al abrir y cerrar conexiones y empuja sus cambios. Dependencias: `realtime` → `presence` → `contacts`, sin ciclos.
- **`typing`** no tiene módulo: `realtime` lo retransmite sin guardar nada, tras comprobar con `conversations` que quien escribe participa.
- **`buzz`** tampoco tiene módulo: `realtime` comprueba con `conversations` que quien lo envía participa, aplica el límite y lo retransmite sin guardar nada.
- **Límites en REST:** el límite de 20 mensajes cada 10 segundos se aplica solo a `message.send` por WebSocket. El envío por REST no lo tiene todavía.
- **Limitación conocida:** las conexiones y los tickets viven en memoria de **una sola instancia**. Para escalar a varias instancias haría falta un broker (Redis pub/sub). Se documenta como decisión futura.

## 10. Ideas para versiones futuras

No forman parte del contrato; se anotan para no perderlas.

- **Persistir el estado elegido** entre sesiones (hoy solo vive en memoria) y pasar a `away` automáticamente tras un rato de inactividad.
- **Guardar el zumbido como mensaje de sistema**, para que quede en el historial (hoy es efímero).
- **Avisar de un zumbido en una conversación que no está abierta**, por ejemplo abriendo su ventana.
- **Grupos:** el modelo de conversaciones ya los admite; faltarían los eventos de altas y bajas de participantes.
- **Editar y borrar mensajes**, y adjuntos.
- **Varias instancias del servidor:** conexiones, tickets y presencia pasarían de la memoria a un broker (Redis pub/sub).