package dev.pedro.messenger.realtime.internal;

import org.springframework.stereotype.Component;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Tickets de un solo uso para abrir el WebSocket. Viven en memoria de esta instancia. */
@Component
class TicketService {

    static final long TTL_SECONDS = 30;

    private record Entry(UUID userId, Instant expiresAt) {}

    private final Map<String, Entry> tickets = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    TicketService(Clock clock) {
        this.clock = clock;
    }

    /** Crea un ticket impredecible, válido 30 segundos y una sola vez. */
    String issue(UUID userId) {
        Instant now = clock.instant();
        tickets.values().removeIf(e -> e.expiresAt().isBefore(now)); // limpieza de caducados
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tickets.put(ticket, new Entry(userId, now.plusSeconds(TTL_SECONDS)));
        return ticket;
    }

    /** Gasta el ticket. Devuelve el usuario si valía; vacío si no existe, caducó o ya se usó. */
    Optional<UUID> consume(String ticket) {
        if (ticket == null) return Optional.empty();
        Entry entry = tickets.remove(ticket); // quitarlo es lo que lo hace de un solo uso
        if (entry == null || entry.expiresAt().isBefore(clock.instant())) return Optional.empty();
        return Optional.of(entry.userId());
    }
}