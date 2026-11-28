package dev.pedro.messenger.realtime.internal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cada 15 s: cierra conexiones sin actividad en 60 s y reinicia contadores. */
@Component
class ConnectionSweeper {

    private static final long IDLE_MS = 60_000;

    private final ConnectionRegistry registry;
    private final MessageRateLimiter limiter;

    ConnectionSweeper(ConnectionRegistry registry, MessageRateLimiter limiter) {
        this.registry = registry;
        this.limiter = limiter;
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
    }
}