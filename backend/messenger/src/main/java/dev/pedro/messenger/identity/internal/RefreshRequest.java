package dev.pedro.messenger.identity.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /api/v1/auth/refresh y /logout. */
public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {}