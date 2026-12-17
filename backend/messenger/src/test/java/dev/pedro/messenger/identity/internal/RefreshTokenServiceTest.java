package dev.pedro.messenger.identity.internal;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RefreshTokenServiceTest {

    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final TestClock clock = new TestClock();
    private final RefreshTokenService service = new RefreshTokenService(tokens, clock, 30);

    private final UUID userId = UUID.randomUUID();
    private final UUID familyId = UUID.randomUUID();

    private RefreshToken stored(String raw, Instant expiresAt, Instant revokedAt) {
        RefreshToken token = new RefreshToken(userId, familyId, RefreshTokenService.hash(raw),
                clock.instant(), expiresAt);
        ReflectionTestUtils.setField(token, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(token, "revokedAt", revokedAt);
        return token;
    }

    private Instant inTheFuture() {
        return clock.instant().plus(Duration.ofDays(1));
    }

    @Test
    void issuedTokenIsStoredHashedNeverInTheClear() {
        String raw = service.issueNewFamily(userId);

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getTokenHash())
                .isEqualTo(RefreshTokenService.hash(raw))
                .isNotEqualTo(raw);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(clock.instant().plus(Duration.ofDays(30)));
    }

    @Test
    void eachNewSessionStartsItsOwnFamily() {
        service.issueNewFamily(userId);
        service.issueNewFamily(userId);

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getFamilyId())
                .isNotEqualTo(saved.getAllValues().get(1).getFamilyId());
    }

    @Test
    void rotatingSpendsTheOldTokenAndKeepsTheFamily() {
        RefreshToken current = stored("viejo", inTheFuture(), null);
        when(tokens.findByTokenHash(RefreshTokenService.hash("viejo"))).thenReturn(Optional.of(current));
        when(tokens.revokeIfActive(eq(current.getId()), any())).thenReturn(1);

        var rotated = service.rotate("viejo");

        assertThat(rotated.userId()).isEqualTo(userId);
        assertThat(rotated.newToken()).isNotEqualTo("viejo");
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getFamilyId()).isEqualTo(familyId);
    }

    @Test
    void unknownTokenIsRejected() {
        when(tokens.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rotate("inventado"))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void reusingASpentTokenRevokesTheWholeFamily() {
        RefreshToken spent = stored("gastado", inTheFuture(), clock.instant());
        when(tokens.findByTokenHash(RefreshTokenService.hash("gastado"))).thenReturn(Optional.of(spent));

        assertThatThrownBy(() -> service.rotate("gastado"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(tokens).revokeFamily(eq(familyId), any());
        verify(tokens, never()).save(any());
    }

    @Test
    void expiredTokenIsRejectedWithoutTouchingTheFamily() {
        RefreshToken expired = stored("caducado", clock.instant().minusSeconds(1), null);
        when(tokens.findByTokenHash(RefreshTokenService.hash("caducado"))).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate("caducado"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(tokens, never()).revokeFamily(any(), any());
    }

    @Test
    void losingTheRaceAgainstAnotherRequestRevokesTheFamily() {
        RefreshToken current = stored("carrera", inTheFuture(), null);
        when(tokens.findByTokenHash(RefreshTokenService.hash("carrera"))).thenReturn(Optional.of(current));
        when(tokens.revokeIfActive(eq(current.getId()), any())).thenReturn(0); // otra petición ganó

        assertThatThrownBy(() -> service.rotate("carrera"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(tokens).revokeFamily(eq(familyId), any());
        verify(tokens, never()).save(any());
    }

    @Test
    void logoutRevokesTheWholeFamily() {
        RefreshToken current = stored("sesion", inTheFuture(), null);
        when(tokens.findByTokenHash(RefreshTokenService.hash("sesion"))).thenReturn(Optional.of(current));

        service.revoke("sesion");

        verify(tokens).revokeFamily(eq(familyId), any());
    }

    @Test
    void logoutWithAnUnknownTokenIsHarmless() {
        when(tokens.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatCode(() -> service.revoke("desconocido")).doesNotThrowAnyException();
        verify(tokens, never()).revokeFamily(any(), any());
    }
}