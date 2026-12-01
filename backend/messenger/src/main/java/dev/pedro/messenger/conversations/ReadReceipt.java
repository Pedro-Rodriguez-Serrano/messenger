package dev.pedro.messenger.conversations;

import java.util.UUID;

/** Hasta qué seq ha leído un participante (0 si ninguno). */
public record ReadReceipt(UUID userId, long lastReadSeq) {}