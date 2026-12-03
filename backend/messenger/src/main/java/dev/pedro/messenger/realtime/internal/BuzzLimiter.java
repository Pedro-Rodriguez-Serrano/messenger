package dev.pedro.messenger.realtime.internal;

import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Un zumbido cada 10 segundos como mucho, por usuario y conversación. */
@Component
class BuzzLimiter {

    private final Map<String, Long> lastBuzz = new ConcurrentHashMap<>();

    /** true si este zumbido puede enviarse; false si llega demasiado pronto tras el anterior. */
    boolean allow(UUID userId, UUID conversationId) {
        long now = System.currentTimeMillis();
        boolean[] allowed = {false};
        lastBuzz.compute(userId + ":" + conversationId, (key, last) -> {
            if (last != null && now - last < Protocol.BUZZ_MIN_INTERVAL_MS) return last;
            allowed[0] = true;
            return now;
        });
        return allowed[0];
    }

    /** Olvida las entradas cuyo plazo ya pasó: no limitarían nada. */
    void purge() {
        long now = System.currentTimeMillis();
        lastBuzz.values().removeIf(time -> now - time >= Protocol.BUZZ_MIN_INTERVAL_MS);
    }
}