package dev.pedro.messenger.conversations;

import java.util.List;
import java.util.UUID;

/**
 * Evento: se creó una conversación nueva. Se publica dentro de la transacción;
 * quien lo escuche con AFTER_COMMIT solo lo recibe si se confirma.
 */
public record ConversationCreated(ConversationView conversation, List<UUID> participantIds) {}