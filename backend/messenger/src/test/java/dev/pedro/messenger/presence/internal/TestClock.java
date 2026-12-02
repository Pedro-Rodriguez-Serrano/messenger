package dev.pedro.messenger.presence.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Reloj que los tests pueden adelantar. */
class TestClock extends Clock {

    private Instant now = Instant.parse("2026-11-20T10:00:00Z");

    void advance(Duration duration) { now = now.plus(duration); }

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return now; }
}