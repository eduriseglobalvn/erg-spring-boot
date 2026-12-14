package com.erg.ergspringboot.lms;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class LmsResultReleaseTest {
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-12-14T08:00:00+07:00");

    @Test
    void practiceIsNeverHeld() {
        assertThat(LmsResultRelease.releaseAt("training", START, START.plusHours(1), 45)).isNull();
        assertThat(LmsResultRelease.releaseAt(null, START, START.plusHours(1), 45)).isNull();
    }

    @Test
    void testReleasesAfterDueAtPlusMargin() {
        assertThat(LmsResultRelease.releaseAt("testing", START, START.plusHours(1), 45))
                .isEqualTo(START.plusHours(1).plusSeconds(90));
        assertThat(LmsResultRelease.releaseAt("test", null, START.plusHours(1), null))
                .isEqualTo(START.plusHours(1).plusSeconds(90));
    }

    @Test
    void testWithoutDueUsesStartPlusDuration() {
        assertThat(LmsResultRelease.releaseAt("testing", START, null, 45)).isEqualTo(START.plusMinutes(45).plusSeconds(90));
    }

    @Test
    void testWithoutAnyEndIsReleasedAtOnce() {
        assertThat(LmsResultRelease.releaseAt("testing", null, null, 45)).isNull();
        assertThat(LmsResultRelease.releaseAt("testing", START, null, null)).isNull();
        assertThat(LmsResultRelease.releaseAt("testing", START, null, 0)).isNull();
    }

    @Test
    void heldOnlyBeforeRelease() {
        OffsetDateTime release = START.plusHours(1);
        assertThat(LmsResultRelease.heldUntil(release, START)).isEqualTo(release);
        assertThat(LmsResultRelease.heldUntil(release, release)).isNull();
        assertThat(LmsResultRelease.heldUntil(release, release.plusSeconds(1))).isNull();
        assertThat(LmsResultRelease.heldUntil(null, START)).isNull();
    }
}
