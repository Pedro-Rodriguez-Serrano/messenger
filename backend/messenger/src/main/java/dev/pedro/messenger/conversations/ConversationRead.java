package dev.pedro.messenger.conversations;

import java.util.List;
import java.util.UUID;

/**
 * Evento: el puntero de lectura de un participante avanzó. Se publica dentro de la transacción;
 * quien lo escuche con AFTER_COMMIT solo lo recibe si se confirma.
 */
public record ConversationRead(UUID conversationId, UUID userId, long upToSeq, List<UUID> participantIds) {}