package dev.pedro.messenger.conversations;

import java.util.List;
import java.util.UUID;

/** Mensajes que le faltaban al cliente en una conversación, en orden ascendente por seq. */
public record ConversationSync(UUID conversationId, List<MessageView> messages, boolean hasMore) {}