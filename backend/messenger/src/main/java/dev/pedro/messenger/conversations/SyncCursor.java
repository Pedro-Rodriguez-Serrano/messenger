package dev.pedro.messenger.conversations;

import java.util.UUID;

/** "De esta conversación, mi último seq conocido es afterSeq". */
public record SyncCursor(UUID conversationId, long afterSeq) {}