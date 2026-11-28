package dev.pedro.messenger.realtime.internal;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Una conexión WebSocket abierta de un usuario. */
final class Connection {

    private final UUID userId;
    private final WebSocketSession session;
    private final AtomicInteger errors = new AtomicInteger();
    private volatile long lastSeen = System.currentTimeMillis();

    Connection(UUID userId, WebSocketSession session) {
        this.userId = userId;
        this.session = session;
    }

    UUID userId() { return userId; }
    WebSocketSession session() { return session; }
    String id() { return session.getId(); }
    AtomicInteger errors() { return errors; }
    long lastSeen() { return lastSeen; }
    void touch() { lastSeen = System.currentTimeMillis(); }

    static void close(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
            // ya estaba cerrada
        }
    }
}