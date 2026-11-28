package dev.pedro.messenger.conversations.internal;

import java.util.List;

/** Página de historial. nextCursor es el "before" de la página siguiente, o null si no hay más. */
public record MessagePageResponse(List<MessageResponse> items, Long nextCursor) {}