package com.erg.ergspringboot.ams.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.ams.AmsException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class QrRateLimitTest {

    private static Clock movable(AtomicReference<Instant> now) {
        return new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
    }

    @Test
    void thirdScanInTheMinuteIsRefusedAndTheNextMinuteStartsFresh() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-12T01:00:10Z"));
        QrRateLimit limit = new QrRateLimit(2, movable(now));
        limit.check("10.0.0.1");
        limit.check("10.0.0.1");
        assertThatThrownBy(() -> limit.check("10.0.0.1")).isInstanceOfSatisfying(AmsException.class, e -> {
            assertThat(e.getStatus().value()).isEqualTo(429);
            assertThat(e.getCode()).isEqualTo("AMS_RATE_LIMITED");
        });
        assertThatCode(() -> limit.check("10.0.0.2")).as("other addresses are unaffected").doesNotThrowAnyException();

        now.set(Instant.parse("2026-11-12T01:01:01Z"));
        assertThatCode(() -> limit.check("10.0.0.1")).doesNotThrowAnyException();
    }
}
