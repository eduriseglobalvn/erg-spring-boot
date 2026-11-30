package com.erg.ergspringboot.ams.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

/**
 * Straight line to a book value of 0 over the useful life of the category, starting the month AFTER the first
 * handover (the month after purchase while nothing was handed over). The monthly amount is rounded to whole VND and
 * the last month carries the remainder, so the total always equals the cost.
 */
public final class Depreciation {

    private Depreciation() {}

    public static long monthly(long cost, int lifeMonths) {
        return BigDecimal.valueOf(cost).divide(BigDecimal.valueOf(lifeMonths), 0, RoundingMode.HALF_UP).longValueExact();
    }

    /** First depreciated month, or null when neither date is known (nothing depreciates yet). */
    public static YearMonth startMonth(LocalDate firstHandover, LocalDate purchase) {
        LocalDate from = firstHandover != null ? firstHandover : purchase;
        return from == null ? null : YearMonth.from(from).plusMonths(1);
    }

    /** Depreciation charged through {@code asOf} inclusive. */
    public static long accumulated(long cost, int lifeMonths, YearMonth start, YearMonth asOf) {
        if (start == null) return 0;
        long months = start.until(asOf, ChronoUnit.MONTHS) + 1;
        if (months <= 0) return 0;
        if (months >= lifeMonths) return cost;
        return Math.min(cost, months * monthly(cost, lifeMonths));
    }

    public static long bookValue(long cost, int lifeMonths, YearMonth start, YearMonth asOf) {
        return cost - accumulated(cost, lifeMonths, start, asOf);
    }
}
