package dev.pedro.messenger.identity.internal;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * Usuario de la aplicación. Se corresponde con la tabla "users".
 * El esquema lo controla Flyway; esta clase solo lo refleja.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 30)
    private String username;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;

    @Column(name = "personal_message", length = 150)
    private String personalMessage;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
        // Constructor vacío que exige JPA
    }

    public User(String username, String email, String passwordHash, String displayName) {
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public String getPersonalMessage() { return personalMessage; }
    public String getAvatarUrl() { return avatarUrl; }
    public Instant getCreatedAt() { return createdAt; }

    /**
     * Cambia el perfil. null = sin cambios. Un mensaje personal vacío lo borra.
     * Las reglas de longitud las comprueba ProfileService antes de llamar aquí.
     */
    public void updateProfile(String displayName, String personalMessage) {
        if (displayName != null) {
            this.displayName = displayName.trim();
        }
        if (personalMessage != null) {
            String trimmed = personalMessage.trim();
            this.personalMessage = trimmed.isEmpty() ? null : trimmed;
        }
    }
}