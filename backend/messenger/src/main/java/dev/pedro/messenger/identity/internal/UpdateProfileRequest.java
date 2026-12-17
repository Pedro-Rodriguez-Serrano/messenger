package dev.pedro.messenger.identity.internal;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cuerpo de PATCH /api/v1/users/me. Los campos ausentes (null) no cambian. */
public record UpdateProfileRequest(
        @Size(max = 50)
        @Pattern(regexp = "(?s).*\\S.*", message = "no puede estar vacío")
        String displayName,

        @Size(max = 150)
        String personalMessage
) {}