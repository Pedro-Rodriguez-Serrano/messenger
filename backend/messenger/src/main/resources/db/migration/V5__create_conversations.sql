-- Módulo: conversations
-- Las claves foráneas solo existen dentro del módulo.
-- user_id / sender_id son UUID sueltos, sin relación hacia users.

CREATE TABLE conversations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    type            VARCHAR(10) NOT NULL,
    -- Solo chats directos: "idMenor:idMayor". Evita duplicar A-B y B-A.
    direct_key      VARCHAR(73),
    -- Último número de secuencia asignado a un mensaje de esta conversación
    last_seq        BIGINT      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_message_at TIMESTAMPTZ,

    CONSTRAINT conversations_type_valid CHECK (type IN ('direct', 'group')),
    -- Los directos tienen clave; los grupos no
    CONSTRAINT conversations_direct_key_rule CHECK ((type = 'direct') = (direct_key IS NOT NULL))
);

CREATE UNIQUE INDEX ux_conversations_direct_key
    ON conversations (direct_key) WHERE direct_key IS NOT NULL;

CREATE TABLE conversation_participants (
    conversation_id UUID        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    user_id         UUID        NOT NULL,
    role            VARCHAR(10) NOT NULL DEFAULT 'member',
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- "He leído hasta el mensaje con este seq". Se usará para el visto.
    last_read_seq   BIGINT      NOT NULL DEFAULT 0,

    PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT participants_role_valid CHECK (role IN ('member', 'admin'))
);

CREATE INDEX ix_participants_user ON conversation_participants (user_id);

CREATE TABLE messages (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    seq             BIGINT      NOT NULL,
    -- Nulo en mensajes de sistema ("Ana se unió al grupo")
    sender_id       UUID,
    type            VARCHAR(10) NOT NULL DEFAULT 'text',
    content         VARCHAR(2000) NOT NULL,
    -- Id generado por el cliente; sirve para no duplicar reintentos
    client_id       UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT messages_type_valid CHECK (type IN ('text', 'system')),
    CONSTRAINT messages_content_not_blank CHECK (length(btrim(content)) > 0)
);

-- Un seq por conversación; además acelera el historial paginado
CREATE UNIQUE INDEX ux_messages_conversation_seq ON messages (conversation_id, seq);
-- Idempotencia: el mismo cliente no puede guardar dos veces el mismo clientId
CREATE UNIQUE INDEX ux_messages_sender_client
    ON messages (sender_id, client_id) WHERE client_id IS NOT NULL;