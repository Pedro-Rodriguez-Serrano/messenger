package dev.pedro.messenger.conversations.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** Clave compuesta de la tabla conversation_participants. */
@Embeddable
public record ParticipantId(
        @Column(name = "conversation_id") UUID conversationId,
        @Column(name = "user_id") UUID userId
) implements Serializable {}