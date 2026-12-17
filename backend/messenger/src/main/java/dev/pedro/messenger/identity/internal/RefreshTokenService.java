package dev.pedro.messenger.identity.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Tokens de refresco opacos, de un solo uso (rotación) y agrupados en familias.
 * Presentar un token ya gastado revoca toda su familia: es la señal de que alguien lo copió.
 */
@Service
public class RefreshTokenService {

    /** Resultado de rotar: a quién pertenece la sesión y el token nuevo, en claro. */
    public record Rotated(UUID userId, String newToken) {}

    private final RefreshTokenRepository tokens;
    private final Clock clock;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository tokens, Clock clock,
                               @Value("${app.security.refresh-ttl-days:30}") long ttlDays) {
        this.tokens = tokens;
        this.clock = clock;
        this.ttl = Duration.ofDays(ttlDays);
    }

    /** Abre una sesión nueva (login o registro). Devuelve el token en claro: es la única vez que existe. */
    @Transactional
    public String issueNewFamily(UUID userId) {
        return create(userId, UUID.randomUUID(), clock.instant());
    }

    /**
     * Gasta el token y emite el siguiente de la misma familia.
     * noRollbackFor: al detectar una reutilización se revoca la familia y después se lanza el error;
     * sin esto, la transacción deshacería la revocación.
     *
     * @throws InvalidRefreshTokenException si no existe, caducó o ya estaba gastado
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Rotated rotate(String rawToken) {
        Instant now = clock.instant();
        RefreshToken current = tokens.findByTokenHash(hash(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);

        if (current.getRevokedAt() != null) {
            // Ya se usó: robo o reintento tardío. Se cierra toda la sesión.
            tokens.revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }
        if (!current.getExpiresAt().isAfter(now)) {
            throw new InvalidRefreshTokenException();
        }
        if (tokens.revokeIfActive(current.getId(), now) == 0) {
            // Otra petición lo gastó justo entre la lectura y ahora
            tokens.revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException();
        }
        return new Rotated(current.getUserId(), create(current.getUserId(), current.getFamilyId(), now));
    }

    /** Cierra la sesión del token. Idempotente: si no existe, no hace nada. */
    @Transactional
    public void revoke(String rawToken) {
        tokens.findByTokenHash(hash(rawToken))
                .ifPresent(token -> tokens.revokeFamily(token.getFamilyId(), clock.instant()));
    }

    /** Borra los caducados. Los revocados pero vigentes se conservan para detectar reutilizaciones. */
    @Scheduled(fixedDelay = 6 * 60 * 60 * 1000)
    @Transactional
    public void purgeExpired() {
        tokens.deleteExpiredBefore(clock.instant());
    }

    private String create(UUID userId, UUID familyId, Instant now) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new RefreshToken(userId, familyId, hash(raw), now, now.plus(ttl)));
        return raw;
    }

    /** SHA-256 en hexadecimal. Basta porque el token ya es aleatorio de 256 bits. */
    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}