package dev.pedro.messenger.conversations;

import dev.pedro.messenger.identity.UserSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Una conversación, tal como la ven otros módulos. Mismos campos que el esquema Conversation del contrato. */
public record ConversationView(UUID id, String type, List<UserSummary> participants,
                               MessageView lastMessage, int unreadCount,
                               List<ReadReceipt> readReceipts, Instant createdAt) {}