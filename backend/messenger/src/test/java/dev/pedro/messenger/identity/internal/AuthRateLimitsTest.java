package dev.pedro.messenger.identity.internal;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthRateLimitsTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneOffset.UTC);
    private final AuthRateLimits limits = new AuthRateLimits(clock);

    @Test
    void tenLoginAttemptsOnTheSameAccountThenBlocked() {
        for (int i = 0; i < 10; i++) limits.checkLogin("1.1.1.1", "ana_92");

        assertThatThrownBy(() -> limits.checkLogin("1.1.1.1", "ana_92"))
                .isInstanceOfSatisfying(TooManyRequestsException.class,
                        e -> assertThat(e.retryAfterSeconds()).isPositive());
    }

    @Test
    void anotherAccountFromTheSameIpIsStillAllowed() {
        for (int i = 0; i < 10; i++) limits.checkLogin("1.1.1.1", "ana_92");

        assertThatCode(() -> limits.checkLogin("1.1.1.1", "pepe")).doesNotThrowAnyException();
    }

    @Test
    void theAccountIsComparedIgnoringCaseAndSpaces() {
        for (int i = 0; i < 10; i++) limits.checkLogin("1.1.1.1", "ANA_92");

        assertThatThrownBy(() -> limits.checkLogin("1.1.1.1", " ana_92 "))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void registrationIsLimitedPerIp() {
        for (int i = 0; i < 20; i++) limits.checkRegister("1.1.1.1");

        assertThatThrownBy(() -> limits.checkRegister("1.1.1.1"))
                .isInstanceOf(TooManyRequestsException.class);
        assertThatCode(() -> limits.checkRegister("2.2.2.2")).doesNotThrowAnyException();
    }

    @Test
    void refreshIsLimitedPerIp() {
        for (int i = 0; i < 60; i++) limits.checkRefresh("1.1.1.1");

        assertThatThrownBy(() -> limits.checkRefresh("1.1.1.1"))
                .isInstanceOf(TooManyRequestsException.class);
    }
}