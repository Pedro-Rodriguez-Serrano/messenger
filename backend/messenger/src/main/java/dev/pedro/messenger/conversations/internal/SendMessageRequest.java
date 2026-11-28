package dev.pedro.messenger.conversations.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Cuerpo de POST /api/v1/conversations/{id}/messages. */
public record SendMessageRequest(
        @NotNull UUID clientId,
        @NotBlank @Size(max = 2000) String content
) {}