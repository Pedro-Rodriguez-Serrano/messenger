package dev.pedro.messenger.presence;

import java.util.Set;
import java.util.UUID;

/**
 * Evento: cambió el estado visible de un usuario. audience son sus amigos, a quienes hay que
 * avisar. chosen es lo que el usuario eligió, para avisar a sus propias pestañas.
 */
public record PresenceChanged(UUID userId, PresenceStatus status, ChosenStatus chosen, Set<UUID> audience) {}