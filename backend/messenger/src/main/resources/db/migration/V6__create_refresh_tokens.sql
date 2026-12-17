-- Módulo: identity
-- Solo se guarda el hash del token de refresco, nunca el valor en claro.
-- La clave foránea a users es válida: ambas tablas son del mismo módulo.

CREATE TABLE refresh_tokens (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- Todos los tokens de una sesión comparten familia: se revocan juntos
    family_id  UUID        NOT NULL,
    -- SHA-256 en hexadecimal (64 caracteres). VARCHAR y no CHAR: Hibernate valida el tipo
    token_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX ux_refresh_tokens_hash ON refresh_tokens (token_hash);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);