package dev.pedro.messenger.realtime.internal;

import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Un typing.start cada 2 segundos como mucho, por usuario y conversación. El exceso se descarta. */
@Component
public class TypingLimiter {

    private static final long FORGET_AFTER_MS = 10_000;

    private final Map<String, Long> lastStart = new ConcurrentHashMap<>();

    /** true si este typing.start puede retransmitirse; false si llega demasiado pronto. */
    public boolean allowStart(UUID userId, UUID conversationId) {
        long now = System.currentTimeMillis();
        boolean[] allowed = {false};
        lastStart.compute(key(userId, conversationId), (k, last) -> {
            if (last != null && now - last < Protocol.TYPING_MIN_INTERVAL_MS) return last;
            allowed[0] = true;
            return now;
        });
        return allowed[0];
    }

    /** Un typing.stop reinicia el contador: el siguiente start pasa de inmediato. */
    public void stopped(UUID userId, UUID conversationId) {
        lastStart.remove(key(userId, conversationId));
    }

    /** Olvida entradas antiguas para no acumular memoria. */
    void purge() {
        long now = System.currentTimeMillis();
        lastStart.values().removeIf(time -> now - time > FORGET_AFTER_MS);
    }

    private static String key(UUID userId, UUID conversationId) {
        return userId + ":" + conversationId;
    }
}