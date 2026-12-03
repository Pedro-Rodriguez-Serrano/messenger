package dev.pedro.messenger.realtime.internal;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

class BuzzLimiterTest {

    private final BuzzLimiter limiter = new BuzzLimiter();
    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID conv1 = UUID.randomUUID();
    private final UUID conv2 = UUID.randomUUID();

    @Test
    void secondBuzzRightAfterTheFirstIsRejected() {
        assertThat(limiter.allow(ana, conv1)).isTrue();
        assertThat(limiter.allow(ana, conv1)).isFalse();
    }

    @Test
    void conversationsAndUsersAreIndependent() {
        limiter.allow(ana, conv1);

        assertThat(limiter.allow(ana, conv2)).isTrue();
        assertThat(limiter.allow(pepe, conv1)).isTrue();
    }

    @Test
    void purgeKeepsRecentEntries() {
        limiter.allow(ana, conv1);
        limiter.purge(); // acaba de usarse: el plazo sigue vigente

        assertThat(limiter.allow(ana, conv1)).isFalse();
    }
}