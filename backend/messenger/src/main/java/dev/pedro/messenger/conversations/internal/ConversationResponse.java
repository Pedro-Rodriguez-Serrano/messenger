package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.conversations.ConversationView;
import dev.pedro.messenger.conversations.ReadReceipt;
import dev.pedro.messenger.identity.UserSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationResponse(UUID id, String type, List<UserSummary> participants,
                                   MessageResponse lastMessage, int unreadCount,
                                   List<ReadReceipt> readReceipts, Instant createdAt) {

    ConversationView toView() {
        return new ConversationView(id, type, participants,
                lastMessage == null ? null : lastMessage.toView(),
                unreadCount, readReceipts, createdAt);
    }
}