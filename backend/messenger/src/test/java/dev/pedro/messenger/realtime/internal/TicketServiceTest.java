package dev.pedro.messenger.realtime.internal;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

class TicketServiceTest {

    /** Reloj que podemos adelantar. */
    static class TestClock extends Clock {
        private Instant now = Instant.parse("2026-11-20T10:00:00Z");

        void advance(Duration duration) { now = now.plus(duration); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final TestClock clock = new TestClock();
    private final TicketService tickets = new TicketService(clock);
    private final UUID ana = UUID.randomUUID();

    @Test
    void ticketWorksOnlyOnce() {
        String ticket = tickets.issue(ana);

        assertThat(tickets.consume(ticket)).contains(ana);
        assertThat(tickets.consume(ticket)).isEmpty();
    }

    @Test
    void expiredTicketIsRejected() {
        String ticket = tickets.issue(ana);
        clock.advance(Duration.ofSeconds(31));

        assertThat(tickets.consume(ticket)).isEmpty();
    }

    @Test
    void unknownOrMissingTicketIsRejected() {
        assertThat(tickets.consume("inventado")).isEmpty();
        assertThat(tickets.consume(null)).isEmpty();
    }

    @Test
    void ticketsAreDifferentEachTime() {
        assertThat(tickets.issue(ana)).isNotEqualTo(tickets.issue(ana));
    }
}