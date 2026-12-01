package dev.pedro.messenger.conversations.internal;

import java.util.UUID;

public record ReadStateResponse(UUID conversationId, long lastReadSeq) {}