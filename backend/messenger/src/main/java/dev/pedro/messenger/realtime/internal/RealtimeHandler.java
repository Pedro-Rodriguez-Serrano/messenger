package dev.pedro.messenger.realtime.internal;

import dev.pedro.messenger.conversations.Messaging;
import dev.pedro.messenger.conversations.MessagingException;
import dev.pedro.messenger.conversations.ReadResult;
import dev.pedro.messenger.conversations.SendResult;
import dev.pedro.messenger.conversations.SyncCursor;
import dev.pedro.messenger.presence.ChosenStatus;
import dev.pedro.messenger.presence.Presence;
import dev.pedro.messenger.presence.PresenceSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Traduce eventos del WebSocket a llamadas de Messaging y Presence. Sin reglas de negocio. */
@Component
class RealtimeHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeHandler.class);
    private static final int MAX_ERRORS = 20; // por ventana de 15 s (la reinicia el barrendero)

    private final BuzzLimiter buzz;
    private final ConnectionRegistry registry;
    private final EventSender sender;
    private final MessageRateLimiter limiter;
    private final OriginTracker origin;
    private final Messaging messaging;
    private final Presence presence;
    private final TypingLimiter typing;
    private final ObjectMapper mapper;

    RealtimeHandler(ConnectionRegistry registry, EventSender sender, MessageRateLimiter limiter,
                    OriginTracker origin, Messaging messaging, Presence presence,
                    TypingLimiter typing, BuzzLimiter buzz, ObjectMapper mapper) {
        this.registry = registry;
        this.sender = sender;
        this.limiter = limiter;
        this.origin = origin;
        this.messaging = messaging;
        this.presence = presence;
        this.typing = typing;
        this.buzz = buzz;
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        if (!(session.getAttributes().get(TicketHandshakeInterceptor.USER_ID) instanceof UUID userId)) {
            Connection.close(session, Protocol.UNAUTHORIZED);
            return;
        }
        // La decoración permite enviar desde varios hilos sin romper la sesión
        Connection connection = new Connection(userId,
                new ConcurrentWebSocketSessionDecorator(session, 5_000, 64 * 1024));

        for (Connection old : registry.add(connection)) {
            // Ya no está registrada, así que su cierre no avisará a presencia: se hace aquí
            announceDisconnected(old);
            Connection.close(old.session(), Protocol.REPLACED);
        }

        try {
            presence.connected(userId, connection.id());
            sender.send(connection, "presence.snapshot", null, snapshotData(userId));
        } catch (Exception e) {
            // Un fallo de presencia no debe impedir que el chat funcione
            log.warn("No se pudo anunciar la presencia de {}: {}", userId, e.toString());
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Connection connection = registry.get(session.getId());
        if (connection == null) return;
        connection.touch();

        if (message.getPayloadLength() > Protocol.MAX_FRAME_BYTES) {
            Connection.close(session, CloseStatus.TOO_BIG_TO_PROCESS);
            return;
        }

        Protocol.Envelope envelope;
        try {
            envelope = mapper.readValue(message.getPayload(), Protocol.Envelope.class);
        } catch (Exception e) {
            fail(connection, null, "INVALID", "Mensaje mal formado");
            return;
        }
        if (envelope == null || envelope.type() == null
                || envelope.v() == null || envelope.v() != Protocol.VERSION) {
            fail(connection, envelope == null ? null : envelope.id(), "INVALID",
                    "Falta type o la versión no es compatible");
            return;
        }

        switch (envelope.type()) {
            case "ping" -> sender.send(connection, "pong", envelope.id(), Map.of());
            case "message.send" -> onSend(connection, envelope);
            case "sync.request" -> onSync(connection, envelope);
            case "read.update" -> onRead(connection, envelope);
            case "presence.update" -> onPresenceUpdate(connection, envelope);
            case "presence.sync" -> onPresenceSync(connection, envelope);
            case "typing.start" -> onTyping(connection, envelope, true);
            case "typing.stop" -> onTyping(connection, envelope, false);
            case "buzz.send" -> onBuzz(connection, envelope);
            default -> fail(connection, envelope.id(), "UNKNOWN_TYPE",
                    "Tipo desconocido: " + envelope.type());
        }
    }

    private void onSend(Connection connection, Protocol.Envelope envelope) {
        Protocol.SendData data = parse(envelope, Protocol.SendData.class);
        if (data == null || data.conversationId() == null || data.clientId() == null
                || data.content() == null || data.content().isBlank()
                || data.content().length() > Protocol.MAX_CONTENT_CHARS) {
            fail(connection, envelope.id(), "INVALID",
                    "message.send requiere conversationId, clientId y content (1-2000 caracteres)");
            return;
        }
        if (!limiter.tryAcquire(connection.userId())) {
            fail(connection, envelope.id(), "RATE_LIMITED", "Demasiados mensajes; espera unos segundos");
            return;
        }

        origin.set(connection.id());
        try {
            SendResult result = messaging.send(connection.userId(), data.conversationId(),
                    data.clientId(), data.content());
            sender.send(connection, "message.ack", envelope.id(),
                    Map.of("duplicate", result.duplicate(), "message", result.message()));
        } catch (MessagingException e) {
            fail(connection, envelope.id(), e.reason().name(), e.getMessage());
        } catch (Exception e) {
            log.error("Error guardando un mensaje", e);
            fail(connection, envelope.id(), "INTERNAL", "Error interno");
        } finally {
            origin.clear();
        }
    }

    private void onSync(Connection connection, Protocol.Envelope envelope) {
        Protocol.SyncData data = parse(envelope, Protocol.SyncData.class);
        if (data == null || data.conversations() == null || data.conversations().isEmpty()
                || data.conversations().size() > Protocol.MAX_SYNC_CONVERSATIONS
                || data.conversations().stream().anyMatch(item -> item == null
                || item.conversationId() == null
                || (item.afterSeq() != null && item.afterSeq() < 0))) {
            fail(connection, envelope.id(), "INVALID",
                    "sync.request requiere de 1 a 50 conversaciones con afterSeq >= 0");
            return;
        }

        List<SyncCursor> cursors = data.conversations().stream()
                .map(item -> new SyncCursor(item.conversationId(),
                        item.afterSeq() == null ? 0 : item.afterSeq()))
                .toList();
        try {
            sender.send(connection, "sync.response", envelope.id(),
                    Map.of("conversations", messaging.sync(connection.userId(), cursors)));
        } catch (MessagingException e) {
            fail(connection, envelope.id(), e.reason().name(), e.getMessage());
        } catch (Exception e) {
            log.error("Error en sync", e);
            fail(connection, envelope.id(), "INTERNAL", "Error interno");
        }
    }

    private void onRead(Connection connection, Protocol.Envelope envelope) {
        Protocol.ReadData data = parse(envelope, Protocol.ReadData.class);
        if (data == null || data.conversationId() == null
                || data.upToSeq() == null || data.upToSeq() < 1) {
            fail(connection, envelope.id(), "INVALID",
                    "read.update requiere conversationId y upToSeq >= 1");
            return;
        }

        origin.set(connection.id()); // esta conexión recibe read.ack, no read
        try {
            ReadResult result = messaging.markRead(connection.userId(), data.conversationId(), data.upToSeq());
            sender.send(connection, "read.ack", envelope.id(),
                    Map.of("conversationId", result.conversationId(), "upToSeq", result.lastReadSeq()));
        } catch (MessagingException e) {
            fail(connection, envelope.id(), e.reason().name(), e.getMessage());
        } catch (Exception e) {
            log.error("Error marcando como leído", e);
            fail(connection, envelope.id(), "INTERNAL", "Error interno");
        } finally {
            origin.clear();
        }
    }

    private void onPresenceUpdate(Connection connection, Protocol.Envelope envelope) {
        Protocol.PresenceData data = parse(envelope, Protocol.PresenceData.class);
        ChosenStatus status = data == null ? null : parseStatus(data.status());
        if (status == null) {
            fail(connection, envelope.id(), "INVALID",
                    "presence.update requiere status: online, busy, away o invisible");
            return;
        }
        try {
            presence.setStatus(connection.userId(), status);
            sender.send(connection, "presence.ack", envelope.id(), Map.of("status", Protocol.wire(status)));
        } catch (Exception e) {
            log.error("Error cambiando el estado", e);
            fail(connection, envelope.id(), "INTERNAL", "Error interno");
        }
    }

    private void onPresenceSync(Connection connection, Protocol.Envelope envelope) {
        try {
            sender.send(connection, "presence.snapshot", envelope.id(), snapshotData(connection.userId()));
        } catch (Exception e) {
            log.error("Error en presence.sync", e);
            fail(connection, envelope.id(), "INTERNAL", "Error interno");
        }
    }

    /**
     * "Está escribiendo": se retransmite a los demás participantes. Es efímero y no tiene respuesta:
     * si no vale (datos malos, conversación ajena, demasiado frecuente), se ignora sin error.
     */
    private void onTyping(Connection connection, Protocol.Envelope envelope, boolean active) {
        Protocol.TypingData data = parse(envelope, Protocol.TypingData.class);
        if (data == null || data.conversationId() == null) return;
        UUID userId = connection.userId();

        if (active && !typing.allowStart(userId, data.conversationId())) return;
        if (!active) typing.stopped(userId, data.conversationId());

        List<UUID> participantIds;
        try {
            participantIds = messaging.participants(userId, data.conversationId());
        } catch (MessagingException e) {
            return; // no participa, o no existe
        } catch (Exception e) {
            log.warn("Error comprobando participantes para typing: {}", e.toString());
            return;
        }

        Map<String, Object> payload = Map.of("conversationId", data.conversationId(),
                "userId", userId, "active", active);
        for (UUID participant : participantIds) {
            if (participant.equals(userId)) continue;
            for (Connection target : registry.of(participant)) {
                sender.send(target, "typing", null, payload);
            }
        }
    }

    /**
     * Zumbido: se retransmite a los demás participantes y no se guarda.
     * Primero se comprueba que quien lo envía participa, y después el límite de uno cada 10 s.
     */
    private void onBuzz(Connection connection, Protocol.Envelope envelope) {
        Protocol.BuzzData data = parse(envelope, Protocol.BuzzData.class);
        if (data == null || data.conversationId() == null) {
            fail(connection, envelope.id(), "INVALID", "buzz.send requiere conversationId");
            return;
        }
        UUID userId = connection.userId();

        List<UUID> participantIds;
        try {
            participantIds = messaging.participants(userId, data.conversationId());
        } catch (MessagingException e) {
            fail(connection, envelope.id(), e.reason().name(), e.getMessage());
            return;
        } catch (Exception e) {
            log.error("Error comprobando participantes para el zumbido", e);
            fail(connection, envelope.id(), "INTERNAL", "Error interno");
            return;
        }

        if (!buzz.allow(userId, data.conversationId())) {
            fail(connection, envelope.id(), "RATE_LIMITED",
                    "Solo puedes enviar un zumbido cada 10 segundos");
            return;
        }

        Map<String, Object> payload = Map.of("conversationId", data.conversationId(), "userId", userId);
        for (UUID participant : participantIds) {
            if (participant.equals(userId)) continue;
            for (Connection target : registry.of(participant)) {
                sender.send(target, "buzz", null, payload);
            }
        }
        sender.send(connection, "buzz.ack", envelope.id(), Map.of("conversationId", data.conversationId()));
    }

    private Protocol.PresenceSnapshotData snapshotData(UUID userId) {
        PresenceSnapshot snapshot = presence.snapshotFor(userId);
        List<Protocol.PresenceItem> items = snapshot.friends().entrySet().stream()
                .map(entry -> new Protocol.PresenceItem(entry.getKey(), Protocol.wire(entry.getValue())))
                .toList();
        return new Protocol.PresenceSnapshotData(Protocol.wire(snapshot.own()), items);
    }

    private static ChosenStatus parseStatus(String raw) {
        if (raw == null) return null;
        try {
            return ChosenStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Convierte el campo data a su forma tipada, o devuelve null si no encaja. */
    private <T> T parse(Protocol.Envelope envelope, Class<T> type) {
        try {
            return mapper.convertValue(envelope.data(), type);
        } catch (Exception e) {
            return null;
        }
    }

    private void fail(Connection connection, UUID replyTo, String code, String message) {
        sender.send(connection, "error", replyTo, Map.of("code", code, "message", message));
        if (connection.errors().incrementAndGet() > MAX_ERRORS) {
            Connection.close(connection.session(), Protocol.TOO_MANY);
        }
    }

    private void announceDisconnected(Connection connection) {
        try {
            presence.disconnected(connection.userId(), connection.id());
        } catch (Exception e) {
            log.warn("No se pudo registrar la desconexión de {}: {}", connection.id(), e.toString());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Connection connection = registry.get(session.getId());
        registry.remove(session.getId());
        if (connection != null) announceDisconnected(connection);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Error de transporte en {}: {}", session.getId(), exception.toString());
    }
}