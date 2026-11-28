package dev.pedro.messenger.conversations;

import java.util.List;
import java.util.UUID;

/**
 * Evento: se guardó un mensaje nuevo. Se publica dentro de la transacción;
 * quien lo escuche con AFTER_COMMIT solo lo recibe si se confirma.
 * participantIds incluye al emisor.
 */
public record MessageSaved(MessageView message, List<UUID> participantIds) {}