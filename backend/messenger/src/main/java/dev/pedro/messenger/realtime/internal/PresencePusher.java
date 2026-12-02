package dev.pedro.messenger.realtime.internal;

import dev.pedro.messenger.presence.PresenceChanged;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.UUID;

/** Empuja los cambios de presencia a los amigos y a las demás pestañas del propio usuario. */
@Component
class PresencePusher {

    private final ConnectionRegistry registry;
    private final EventSender sender;

    PresencePusher(ConnectionRegistry registry, EventSender sender) {
        this.registry = registry;
        this.sender = sender;
    }

    /** Presencia no es transaccional: un @EventListener normal, síncrono. */
    @EventListener
    void onPresenceChanged(PresenceChanged event) {
        // Los amigos ven el estado visible
        String visible = Protocol.wire(event.status());
        for (UUID friendId : event.audience()) {
            push(friendId, event.userId(), visible);
        }
        // Las demás pestañas del propio usuario ven lo que eligió, incluido "invisible"
        push(event.userId(), event.userId(), Protocol.wire(event.chosen()));
    }

    private void push(UUID recipient, UUID subject, String status) {
        for (Connection connection : registry.of(recipient)) {
            sender.send(connection, "presence", null, Map.of("userId", subject, "status", status));
        }
    }
}