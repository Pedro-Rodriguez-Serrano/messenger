package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.identity.UserSummary;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import dev.pedro.messenger.conversations.ConversationView;

public record ConversationResponse(UUID id, String type, List<UserSummary> participants,
                                   MessageResponse lastMessage, Instant createdAt) {
    ConversationView toView() {
        return new ConversationView(id, type, participants,
                lastMessage == null ? null : lastMessage.toView(), createdAt);
    }
}