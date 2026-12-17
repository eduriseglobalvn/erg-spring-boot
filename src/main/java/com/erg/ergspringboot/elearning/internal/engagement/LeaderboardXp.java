package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * Periods and windows of the "Thi đua" board (design H03): only XP ranks students, never their scores. The XP is the rank
 * ledger's ({@link RankEngine}, spec 07/12/2026); the streak is shown but no longer multiplies XP.
 */
public final class LeaderboardXp {

    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** COURSE: the school year, 1 Sep - 31 Aug (the class has no course entity yet). */
    public enum Period { WEEK, MONTH, TERM, COURSE }

    enum Scope { CLASS, GRADE }

    /** {@code [start, end)} in Vietnam time. */
    record Window(ZonedDateTime start, ZonedDateTime end) {
        Window previous(Period period) {
            return window(period, start.minusDays(1));
        }
    }

    private LeaderboardXp() {
    }

    static Period period(String value) {
        if (value == null || value.isBlank()) return Period.WEEK;
        return Period.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    static Scope scope(String value) {
        if (value == null || value.isBlank()) return Scope.CLASS;
        return Scope.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    /** Week from Monday; term I is 1 Sep – 15 Jan, term II 16 Jan – 31 Aug. */
    static Window window(Period period, ZonedDateTime at) {
        LocalDate day = at.withZoneSameInstant(ZONE).toLocalDate();
        LocalDate start;
        LocalDate end;
        switch (period) {
            case WEEK -> {
                start = day.with(DayOfWeek.MONDAY);
                end = start.plusWeeks(1);
            }
            case COURSE -> {
                start = LocalDate.of(day.getMonthValue() >= 9 ? day.getYear() : day.getYear() - 1, 9, 1);
                end = start.plusYears(1);
            }
            case MONTH -> {
                start = day.withDayOfMonth(1);
                end = start.plusMonths(1);
            }
            default -> {
                LocalDate termOneStart = LocalDate.of(day.getMonth().compareTo(Month.SEPTEMBER) >= 0 ? day.getYear() : day.getYear() - 1, 9, 1);
                LocalDate termTwoStart = LocalDate.of(termOneStart.getYear() + 1, 1, 16);
                boolean termOne = day.isBefore(termTwoStart);
                start = termOne ? termOneStart : termTwoStart;
                end = termOne ? termTwoStart : LocalDate.of(termTwoStart.getYear(), 9, 1);
            }
        }
        return new Window(start.atStartOfDay(ZONE), end.atStartOfDay(ZONE));
    }

    /** The most XP a first hand-in can earn ({@link RankEngine}): full accuracy and speed, plus on time before the deadline. */
    public static int maxHandInXp(boolean beforeDeadline) {
        return RankEngine.Rules.V2.accuracy() + RankEngine.Rules.V2.speed() + (beforeDeadline ? RankEngine.Rules.V2.onTime() : 0);
    }

    /** Consecutive days with a hand-in, ending today or (not yet done today) yesterday. */
    static int streak(Set<LocalDate> days, LocalDate today) {
        LocalDate day = days.contains(today) ? today : today.minusDays(1);
        int count = 0;
        while (days.contains(day)) {
            count++;
            day = day.minusDays(1);
        }
        return count;
    }

    /** School year (start year) a day belongs to: 1 Sep - 31 Aug. */
    public static int schoolYearStart(LocalDate day) {
        return day.getMonthValue() >= 9 ? day.getYear() : day.getYear() - 1;
    }
}
