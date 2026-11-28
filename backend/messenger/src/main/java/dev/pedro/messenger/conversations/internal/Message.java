package dev.pedro.messenger.conversations.internal;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private UUID conversationId;

    @Column(nullable = false, updatable = false)
    private long seq;

    @Column(name = "sender_id", updatable = false)
    private UUID senderId;

    @Column(nullable = false, length = 10)
    private String type;

    @Column(nullable = false, length = 2000)
    private String content;

    @Column(name = "client_id", updatable = false)
    private UUID clientId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Message() {
        // Constructor vacío que exige JPA
    }

    Message(UUID conversationId, long seq, UUID senderId, String content, UUID clientId) {
        this.conversationId = conversationId;
        this.seq = seq;
        this.senderId = senderId;
        this.type = "text";
        this.content = content;
        this.clientId = clientId;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getConversationId() { return conversationId; }
    public long getSeq() { return seq; }
    public UUID getSenderId() { return senderId; }
    public String getType() { return type; }
    public String getContent() { return content; }
    public UUID getClientId() { return clientId; }
    public Instant getCreatedAt() { return createdAt; }
}