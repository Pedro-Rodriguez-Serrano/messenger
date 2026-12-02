package dev.pedro.messenger.presence;

import java.util.UUID;

/** API pública de presencia para otros módulos (por ejemplo, el gateway de tiempo real). */
public interface Presence {

    /** Registra una conexión abierta. La primera conexión de un usuario lo anuncia como conectado. */
    void connected(UUID userId, String connectionId);

    /** Registra una conexión cerrada. Si era la última, el aviso de desconexión espera 5 segundos. */
    void disconnected(UUID userId, String connectionId);

    /** Cambia el estado elegido. Se ignora si el usuario no tiene ninguna conexión. */
    void setStatus(UUID userId, ChosenStatus status);

    /** Estado de los amigos del usuario (solo los no desconectados) y el estado elegido por él. */
    PresenceSnapshot snapshotFor(UUID viewer);
}