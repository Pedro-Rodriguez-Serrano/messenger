package dev.pedro.messenger.realtime.internal;

import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Quién está conectado. Solo vive en memoria de esta instancia. */
@Component
class ConnectionRegistry {

    static final int MAX_PER_USER = 5;

    private final Map<UUID, ConcurrentLinkedDeque<Connection>> byUser = new ConcurrentHashMap<>();
    private final Map<String, Connection> bySession = new ConcurrentHashMap<>();

    /** Registra la conexión y devuelve las más antiguas que sobran (límite por usuario). */
    List<Connection> add(Connection connection) {
        List<Connection> evicted = new ArrayList<>();
        byUser.compute(connection.userId(), (id, deque) -> {
            ConcurrentLinkedDeque<Connection> d = deque == null ? new ConcurrentLinkedDeque<>() : deque;
            d.addLast(connection);
            while (d.size() > MAX_PER_USER) {
                evicted.add(d.pollFirst());
            }
            return d;
        });
        bySession.put(connection.id(), connection);
        evicted.forEach(old -> bySession.remove(old.id()));
        return evicted;
    }

    void remove(String sessionId) {
        Connection connection = bySession.remove(sessionId);
        if (connection == null) return;
        byUser.computeIfPresent(connection.userId(), (id, deque) -> {
            deque.remove(connection);
            return deque.isEmpty() ? null : deque;
        });
    }

    Connection get(String sessionId) {
        return bySession.get(sessionId);
    }

    List<Connection> of(UUID userId) {
        ConcurrentLinkedDeque<Connection> deque = byUser.get(userId);
        return deque == null ? List.of() : new ArrayList<>(deque);
    }

    Collection<Connection> all() {
        return new ArrayList<>(bySession.values());
    }
}