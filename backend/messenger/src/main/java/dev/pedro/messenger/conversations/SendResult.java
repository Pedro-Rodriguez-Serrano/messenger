package dev.pedro.messenger.conversations;

/** Resultado de guardar un mensaje. duplicate = true si era un reintento ya guardado. */
public record SendResult(MessageView message, boolean duplicate) {}