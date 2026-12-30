package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class StudentRankSweepTest {

    @Test
    void theWholeWindowIsSweptAtTheStartAndOnceANight() {
        Instant noon = Instant.parse("2026-12-30T05:00:00Z"); // 12:00 in Vietnam
        Instant night = Instant.parse("2026-12-30T15:30:00Z"); // 22:30
        assertThat(StudentRankJob.sweepDays(noon, Instant.EPOCH)).isEqualTo(StudentRankJob.SWEEP_DAYS);
        assertThat(StudentRankJob.sweepDays(noon, noon.minusSeconds(86_400))).isEqualTo(StudentRankJob.DAY_SWEEP_DAYS);
        assertThat(StudentRankJob.sweepDays(night, noon)).isEqualTo(StudentRankJob.SWEEP_DAYS);
        assertThat(StudentRankJob.sweepDays(night.plusSeconds(900), night)).isEqualTo(StudentRankJob.DAY_SWEEP_DAYS);
    }
}
