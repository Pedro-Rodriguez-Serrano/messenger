package dev.pedro.messenger.conversations.internal;

import java.time.Instant;
import java.util.UUID;
import dev.pedro.messenger.conversations.MessageView;

public record MessageResponse(UUID id, UUID conversationId, long seq, UUID senderId,
                              String type, String content, UUID clientId, Instant createdAt) {
    static MessageResponse from(Message m) {
        return new MessageResponse(m.getId(), m.getConversationId(), m.getSeq(), m.getSenderId(),
                m.getType(), m.getContent(), m.getClientId(), m.getCreatedAt());
    }

    MessageView toView() {
        return new MessageView(id, conversationId, seq, senderId, type, content, clientId, createdAt);
    }
}