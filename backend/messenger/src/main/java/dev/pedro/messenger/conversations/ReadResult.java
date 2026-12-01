package dev.pedro.messenger.conversations;

import java.util.UUID;

/** Resultado de marcar como leído. advanced = false si el puntero ya estaba igual o más adelante. */
public record ReadResult(UUID conversationId, long lastReadSeq, boolean advanced) {}