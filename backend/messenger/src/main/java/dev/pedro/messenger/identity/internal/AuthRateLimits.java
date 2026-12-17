package dev.pedro.messenger.identity.internal;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.util.Locale;

/** Límites de los endpoints de autenticación. En memoria y por IP: una sola instancia de servidor. */
@Component
class AuthRateLimits {

    private static final long MINUTE = 60_000;

    private final SlidingWindowLimiter registerByIp;
    private final SlidingWindowLimiter loginByIp;
    private final SlidingWindowLimiter loginByAccount;
    private final SlidingWindowLimiter refreshByIp;

    AuthRateLimits(Clock clock) {
        this.registerByIp = new SlidingWindowLimiter(20, 60 * MINUTE, clock::millis);
        this.loginByIp = new SlidingWindowLimiter(30, 5 * MINUTE, clock::millis);
        this.loginByAccount = new SlidingWindowLimiter(10, 5 * MINUTE, clock::millis);
        this.refreshByIp = new SlidingWindowLimiter(60, MINUTE, clock::millis);
    }

    void checkRegister(String ip) {
        enforce(registerByIp.tryAcquire(ip));
    }

    /** Limita por IP y, además, por la combinación IP + cuenta, para frenar el adivinar contraseñas. */
    void checkLogin(String ip, String identifier) {
        enforce(loginByIp.tryAcquire(ip));
        enforce(loginByAccount.tryAcquire(ip + "|" + identifier.trim().toLowerCase(Locale.ROOT)));
    }

    void checkRefresh(String ip) {
        enforce(refreshByIp.tryAcquire(ip));
    }

    @Scheduled(fixedDelay = 10 * MINUTE)
    void purge() {
        registerByIp.purge();
        loginByIp.purge();
        loginByAccount.purge();
        refreshByIp.purge();
    }

    private static void enforce(long retryAfterMs) {
        if (retryAfterMs > 0) {
            throw new TooManyRequestsException((retryAfterMs + 999) / 1000);
        }
    }
}