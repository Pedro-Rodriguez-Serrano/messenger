package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.identity.UserSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationResponse(UUID id, String type, List<UserSummary> participants,
                                   MessageResponse lastMessage, Instant createdAt) {}