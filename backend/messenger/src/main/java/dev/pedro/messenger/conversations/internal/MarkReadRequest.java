package dev.pedro.messenger.conversations.internal;

import jakarta.validation.constraints.Min;

/** Cuerpo de POST /api/v1/conversations/{id}/read. */
public record MarkReadRequest(@Min(1) long upToSeq) {}