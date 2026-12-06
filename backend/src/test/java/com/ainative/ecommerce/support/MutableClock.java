package com.ainative.ecommerce.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * A {@link Clock} that tests can set and move forward, for expiry and rate-limit windows
 * (plan.md → Testing Approach). Instants are kept at microsecond precision, the precision of
 * PostgreSQL {@code TIMESTAMPTZ}, so values read back from the database compare equal.
 */
public final class MutableClock extends Clock {

    private volatile Instant instant;
    private final ZoneId zone;

    public MutableClock() {
        this(now(), ZoneOffset.UTC);
    }

    private MutableClock(Instant instant, ZoneId zone) {
        this.instant = instant;
        this.zone = zone;
    }

    /** Sets the clock back to the current real time. */
    public void reset() {
        this.instant = now();
    }

    public void setInstant(Instant instant) {
        this.instant = Objects.requireNonNull(instant, "instant").truncatedTo(ChronoUnit.MICROS);
    }

    public void advance(Duration duration) {
        this.instant = instant.plus(duration).truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public Instant instant() {
        return instant;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(instant, zone);
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
