package dev.pedro.messenger.realtime.internal;

import org.springframework.stereotype.Component;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Máximo 20 mensajes cada 10 segundos por usuario (ventana deslizante). */
@Component
class MessageRateLimiter {

    static final int MAX = 20;
    static final long WINDOW_MS = 10_000;

    private final Map<UUID, Deque<Long>> hits = new ConcurrentHashMap<>();

    boolean tryAcquire(UUID userId) {
        long now = System.currentTimeMillis();
        Deque<Long> queue = hits.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && now - queue.peekFirst() > WINDOW_MS) {
                queue.pollFirst();
            }
            if (queue.size() >= MAX) return false;
            queue.addLast(now);
            return true;
        }
    }

    /** Olvida a los usuarios sin actividad reciente, para no acumular memoria. */
    void purge() {
        long now = System.currentTimeMillis();
        hits.entrySet().removeIf(entry -> {
            Deque<Long> queue = entry.getValue();
            synchronized (queue) {
                return queue.isEmpty() || now - queue.peekLast() > WINDOW_MS;
            }
        });
    }
}