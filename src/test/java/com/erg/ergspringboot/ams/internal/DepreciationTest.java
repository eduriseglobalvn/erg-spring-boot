package com.erg.ergspringboot.ams.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class DepreciationTest {

    @Test
    void startsTheMonthAfterTheFirstHandoverOrElseAfterPurchase() {
        assertThat(Depreciation.startMonth(LocalDate.of(2025, 8, 25), LocalDate.of(2025, 3, 1))).isEqualTo(YearMonth.of(2025, 9));
        assertThat(Depreciation.startMonth(null, LocalDate.of(2025, 12, 31))).isEqualTo(YearMonth.of(2026, 1));
        assertThat(Depreciation.startMonth(null, null)).isNull();
    }

    @Test
    void chargesNothingInTheMonthOfHandoverAndOneMonthAfter() {
        YearMonth start = Depreciation.startMonth(LocalDate.of(2026, 11, 5), null);
        assertThat(Depreciation.accumulated(36_000_000, 36, start, YearMonth.of(2026, 11))).isZero();
        assertThat(Depreciation.accumulated(36_000_000, 36, start, YearMonth.of(2026, 12))).isEqualTo(1_000_000);
    }

    @Test
    void matchesThePortalFixtureFifteenMonthsAfterAugust2025Purchase() {
        YearMonth start = Depreciation.startMonth(null, LocalDate.of(2025, 8, 12));
        long accumulated = Depreciation.accumulated(12_150_000, 36, start, YearMonth.of(2026, 11));
        assertThat(accumulated).isEqualTo(15 * Depreciation.monthly(12_150_000, 36));
        assertThat(Depreciation.bookValue(12_150_000, 36, start, YearMonth.of(2026, 11))).isEqualTo(12_150_000 - accumulated);
    }

    @Test
    void lastMonthCarriesTheRoundingRemainderSoTheBookValueEndsAtZero() {
        long cost = 10_000_000;
        YearMonth start = YearMonth.of(2026, 1);
        assertThat(Depreciation.monthly(cost, 36)).isEqualTo(277_778);
        assertThat(Depreciation.accumulated(cost, 36, start, YearMonth.of(2028, 11))).isEqualTo(35 * 277_778);
        assertThat(Depreciation.bookValue(cost, 36, start, YearMonth.of(2028, 12))).isZero();
        assertThat(Depreciation.bookValue(cost, 36, start, YearMonth.of(2035, 1))).isZero();
    }

    @Test
    void withoutADateNothingDepreciatesYet() {
        assertThat(Depreciation.bookValue(5_000_000, 36, null, YearMonth.of(2026, 11))).isEqualTo(5_000_000);
    }
}
