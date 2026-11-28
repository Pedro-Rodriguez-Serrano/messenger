package dev.pedro.messenger.conversations.internal;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Cuerpo de POST /api/v1/conversations. */
public record OpenConversationRequest(@NotNull UUID userId) {}