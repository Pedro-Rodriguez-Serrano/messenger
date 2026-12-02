package dev.pedro.messenger.presence.internal;

import dev.pedro.messenger.contacts.ContactDirectory;
import dev.pedro.messenger.presence.ChosenStatus;
import dev.pedro.messenger.presence.Presence;
import dev.pedro.messenger.presence.PresenceChanged;
import dev.pedro.messenger.presence.PresenceSnapshot;
import dev.pedro.messenger.presence.PresenceStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Estado de presencia en memoria de esta instancia.
 * El estado se modifica bajo cerrojo; los eventos se publican después de soltarlo,
 * para no mantenerlo mientras los oyentes escriben en sockets.
 */
@Service
public class PresenceService implements Presence {

    static final Duration GRACE = Duration.ofSeconds(5);

    private static final Logger log = LoggerFactory.getLogger(PresenceService.class);

    private static final class UserState {
        final Set<String> connections = new HashSet<>();
        ChosenStatus chosen = ChosenStatus.ONLINE;
        /** Cuándo se quedó sin conexiones; null mientras tenga alguna. */
        Instant emptySince;
        /** Lo último que se anunció a los amigos. */
        PresenceStatus published = PresenceStatus.OFFLINE;
    }

    private record Change(UUID userId, PresenceStatus status, ChosenStatus chosen) {}

    private final Map<UUID, UserState> states = new HashMap<>();
    private final ContactDirectory contacts;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public PresenceService(ContactDirectory contacts, Clock clock, ApplicationEventPublisher events) {
        this.contacts = contacts;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public void connected(UUID userId, String connectionId) {
        Change change;
        synchronized (this) {
            UserState state = states.computeIfAbsent(userId, id -> new UserState());
            state.connections.add(connectionId);
            state.emptySince = null; // volvió dentro del margen: no hay parpadeo
            change = update(userId, state);
        }
        publish(change);
    }

    @Override
    public synchronized void disconnected(UUID userId, String connectionId) {
        UserState state = states.get(userId);
        if (state == null) return;
        state.connections.remove(connectionId);
        if (state.connections.isEmpty()) {
            state.emptySince = clock.instant();
        }
    }

    @Override
    public void setStatus(UUID userId, ChosenStatus status) {
        Change change;
        synchronized (this) {
            UserState state = states.get(userId);
            if (state == null || state.connections.isEmpty() || state.chosen == status) return;
            state.chosen = status;
            change = update(userId, state);
        }
        publish(change);
    }

    @Override
    public PresenceSnapshot snapshotFor(UUID viewer) {
        Set<UUID> friends = contacts.friendIds(viewer); // consulta a la BDD, fuera del cerrojo
        synchronized (this) {
            Map<UUID, PresenceStatus> visible = new LinkedHashMap<>();
            for (UUID friend : friends) {
                UserState state = states.get(friend);
                if (state != null && state.published != PresenceStatus.OFFLINE) {
                    visible.put(friend, state.published);
                }
            }
            UserState own = states.get(viewer);
            return new PresenceSnapshot(own == null ? ChosenStatus.ONLINE : own.chosen, visible);
        }
    }

    /** Cada 2 s: anuncia como desconectados a quienes llevan más de 5 s sin ninguna conexión. */
    @Scheduled(fixedDelay = 2_000)
    public void sweep() {
        List<Change> changes = new ArrayList<>();
        synchronized (this) {
            Instant limit = clock.instant().minus(GRACE);
            Iterator<Map.Entry<UUID, UserState>> it = states.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, UserState> entry = it.next();
                UserState state = entry.getValue();
                if (state.connections.isEmpty() && state.emptySince != null
                        && !state.emptySince.isAfter(limit)) {
                    Change change = update(entry.getKey(), state);
                    if (change != null) changes.add(change);
                    it.remove(); // se olvida también su estado elegido
                }
            }
        }
        changes.forEach(this::publish);
    }

    /** Recalcula el estado visible. Si cambió respecto a lo anunciado, devuelve el cambio a publicar. */
    private Change update(UUID userId, UserState state) {
        PresenceStatus effective = effective(state);
        if (effective == state.published) return null;
        state.published = effective;
        return new Change(userId, effective, state.chosen);
    }

    private static PresenceStatus effective(UserState state) {
        if (state.connections.isEmpty()) return PresenceStatus.OFFLINE;
        return switch (state.chosen) {
            case ONLINE -> PresenceStatus.ONLINE;
            case BUSY -> PresenceStatus.BUSY;
            case AWAY -> PresenceStatus.AWAY;
            case INVISIBLE -> PresenceStatus.OFFLINE;
        };
    }

    private void publish(Change change) {
        if (change == null) return;
        try {
            events.publishEvent(new PresenceChanged(change.userId(), change.status(),
                    change.chosen(), contacts.friendIds(change.userId())));
        } catch (Exception e) {
            log.warn("No se pudo anunciar el cambio de presencia de {}: {}", change.userId(), e.toString());
        }
    }
}