package dev.pedro.messenger.identity.internal;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenServiceTest {

    private static SecretKey key(String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    private final SecretKey key = key("0123456789abcdef0123456789abcdef");
    private final JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    private final JwtDecoder decoder =
            NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    private final TokenService service = new TokenService(encoder, 900);

    private final UUID userId = UUID.randomUUID();

    private User ana() {
        User user = new User("ana_92", "ana@mail.com", "hash", "Ana");
        ReflectionTestUtils.setField(user, "id", userId);
        return user;
    }

    @Test
    void theTokenCarriesTheUserIdAndExpiresInFifteenMinutes() {
        var issued = service.issue(ana());

        Jwt jwt = decoder.decode(issued.value());
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("username")).isEqualTo("ana_92");
        assertThat(issued.expiresInSeconds()).isEqualTo(900);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofSeconds(900));
    }

    @Test
    void aTokenSignedWithAnotherKeyIsRejected() {
        String token = service.issue(ana()).value();
        JwtDecoder other = NimbusJwtDecoder.withSecretKey(key("ffffffffffffffffffffffffffffffff"))
                .macAlgorithm(MacAlgorithm.HS256).build();

        assertThatThrownBy(() -> other.decode(token)).isInstanceOf(JwtException.class);
    }
}