package dev.pedro.messenger.conversations.internal;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "conversation_participants")
public class ConversationParticipant {

    @EmbeddedId
    private ParticipantId id;

    @Column(nullable = false, length = 10)
    private String role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    @Column(name = "last_read_seq", nullable = false)
    private long lastReadSeq;

    protected ConversationParticipant() {
        // Constructor vacío que exige JPA
    }

    ConversationParticipant(UUID conversationId, UUID userId) {
        this.id = new ParticipantId(conversationId, userId);
        this.role = "member";
        this.joinedAt = Instant.now();
        this.lastReadSeq = 0;
    }

    public ParticipantId getId() { return id; }

    public long getLastReadSeq() { return lastReadSeq; }
}