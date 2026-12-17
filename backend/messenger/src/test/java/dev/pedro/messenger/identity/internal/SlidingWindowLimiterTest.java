package dev.pedro.messenger.identity.internal;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.assertj.core.api.Assertions.assertThat;

class SlidingWindowLimiterTest {

    private final AtomicLong now = new AtomicLong(1_000);
    private final SlidingWindowLimiter limiter = new SlidingWindowLimiter(3, 10_000, now::get);

    @Test
    void allowsUpToTheLimitThenBlocks() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("ip")).isZero();
        }
        assertThat(limiter.tryAcquire("ip")).isPositive();
    }

    @Test
    void reportsHowLongUntilASlotFreesUp() {
        for (int i = 0; i < 3; i++) limiter.tryAcquire("ip"); // los tres en t = 1000
        now.set(4_000);

        assertThat(limiter.tryAcquire("ip")).isEqualTo(7_000); // hasta t = 11000
    }

    @Test
    void slotsFreeUpOnceTheWindowPasses() {
        for (int i = 0; i < 3; i++) limiter.tryAcquire("ip");
        now.set(11_000);

        assertThat(limiter.tryAcquire("ip")).isZero();
    }

    @Test
    void keysAreIndependent() {
        for (int i = 0; i < 3; i++) limiter.tryAcquire("ip-1");

        assertThat(limiter.tryAcquire("ip-2")).isZero();
    }
}