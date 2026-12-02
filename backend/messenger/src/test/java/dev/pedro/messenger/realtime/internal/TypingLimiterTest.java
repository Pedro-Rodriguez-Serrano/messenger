package dev.pedro.messenger.realtime.internal;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

class TypingLimiterTest {

    private final TypingLimiter limiter = new TypingLimiter();
    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID conv1 = UUID.randomUUID();
    private final UUID conv2 = UUID.randomUUID();

    @Test
    void secondStartRightAfterTheFirstIsDropped() {
        assertThat(limiter.allowStart(ana, conv1)).isTrue();
        assertThat(limiter.allowStart(ana, conv1)).isFalse();
    }

    @Test
    void stopResetsTheCounter() {
        limiter.allowStart(ana, conv1);
        limiter.stopped(ana, conv1);

        assertThat(limiter.allowStart(ana, conv1)).isTrue();
    }

    @Test
    void conversationsAndUsersAreIndependent() {
        limiter.allowStart(ana, conv1);

        assertThat(limiter.allowStart(ana, conv2)).isTrue();
        assertThat(limiter.allowStart(pepe, conv1)).isTrue();
    }
}