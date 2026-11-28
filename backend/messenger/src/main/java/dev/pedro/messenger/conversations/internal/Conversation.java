package dev.pedro.messenger.conversations.internal;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Tabla "conversations". Se crea con SQL nativo (ver ConversationRepository); JPA solo la lee y actualiza. */
@Entity
@Table(name = "conversations")
public class Conversation {

    @Id
    private UUID id;

    @Column(nullable = false, length = 10)
    private String type;

    @Column(name = "direct_key", length = 73)
    private String directKey;

    @Column(name = "last_seq", nullable = false)
    private long lastSeq;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    protected Conversation() {
        // Constructor vacío que exige JPA
    }

    /** Reserva y devuelve el siguiente número de secuencia. Llamar solo con la fila bloqueada. */
    long nextSeq() {
        lastSeq += 1;
        lastMessageAt = Instant.now();
        return lastSeq;
    }

    Instant lastActivity() {
        return lastMessageAt != null ? lastMessageAt : createdAt;
    }

    public UUID getId() { return id; }
    public String getType() { return type; }
    public long getLastSeq() { return lastSeq; }
    public Instant getCreatedAt() { return createdAt; }
}