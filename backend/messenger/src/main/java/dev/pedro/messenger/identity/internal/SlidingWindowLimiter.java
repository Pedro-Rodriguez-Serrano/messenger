package dev.pedro.messenger.identity.internal;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Ventana deslizante en memoria: como mucho "max" intentos por clave en "windowMs". */
final class SlidingWindowLimiter {

    private final int max;
    private final long windowMs;
    private final LongSupplier now;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    SlidingWindowLimiter(int max, long windowMs, LongSupplier now) {
        this.max = max;
        this.windowMs = windowMs;
        this.now = now;
    }

    /** Devuelve 0 si se permite (y apunta el intento); si no, los milisegundos hasta que se libere un hueco. */
    long tryAcquire(String key) {
        long t = now.getAsLong();
        Deque<Long> queue = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && t - queue.peekFirst() >= windowMs) {
                queue.pollFirst();
            }
            if (queue.size() >= max) {
                return Math.max(1, windowMs - (t - queue.peekFirst()));
            }
            queue.addLast(t);
            return 0;
        }
    }

    /** Olvida las claves sin actividad reciente, para no acumular memoria. */
    void purge() {
        long t = now.getAsLong();
        hits.entrySet().removeIf(entry -> {
            Deque<Long> queue = entry.getValue();
            synchronized (queue) {
                return queue.isEmpty() || t - queue.peekLast() >= windowMs;
            }
        });
    }
}