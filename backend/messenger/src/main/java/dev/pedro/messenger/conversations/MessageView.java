package dev.pedro.messenger.conversations;

import java.time.Instant;
import java.util.UUID;

/** Un mensaje guardado, tal como lo ven otros módulos. Mismos campos que el esquema Message del contrato. */
public record MessageView(UUID id, UUID conversationId, long seq, UUID senderId,
                          String type, String content, UUID clientId, Instant createdAt) {}