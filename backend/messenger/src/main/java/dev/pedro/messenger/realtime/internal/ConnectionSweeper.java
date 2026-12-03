package dev.pedro.messenger.realtime.internal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cada 15 s: cierra conexiones sin actividad en 60 s, reinicia contadores y purga limitadores. */
@Component
class ConnectionSweeper {

    private static final long IDLE_MS = 60_000;

    private final ConnectionRegistry registry;
    private final MessageRateLimiter limiter;
    private final TypingLimiter typingLimiter;
    private final BuzzLimiter buzzLimiter;

    ConnectionSweeper(ConnectionRegistry registry, MessageRateLimiter limiter,
                      TypingLimiter typingLimiter, BuzzLimiter buzzLimiter) {
        this.registry = registry;
        this.limiter = limiter;
        this.typingLimiter = typingLimiter;
        this.buzzLimiter = buzzLimiter;
    }

    @Scheduled(fixedDelay = 15_000)
    void sweep() {
        long now = System.currentTimeMillis();
        for (Connection connection : registry.all()) {
            connection.errors().set(0);
            if (now - connection.lastSeen() > IDLE_MS) {
                Connection.close(connection.session(), Protocol.IDLE);
            }
        }
        limiter.purge();
        typingLimiter.purge();
        buzzLimiter.purge();
    }
}