package dev.pedro.messenger.presence;

import java.util.Map;
import java.util.UUID;

/** Foto para un usuario: su estado elegido y el de sus amigos que no están desconectados. */
public record PresenceSnapshot(ChosenStatus own, Map<UUID, PresenceStatus> friends) {}