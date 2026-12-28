package com.erg.ergspringboot.timekeeping.internal.schedule;

import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Which of a loaded list of shifts applies to a day, and what a day on a shift is worth. No I/O. */
public final class ShiftRules {

    private ShiftRules() {}

    /** What one leave day on the shift counts. */
    public static BigDecimal leaveUnits(TkShift shift) {
        return shift.isCompany() ? shift.getWorkUnits().stripTrailingZeros() : BigDecimal.ONE;
    }

    /**
     * The shift in effect on {@code date}, from a list loaded with {@link WorkContextResolver#shiftsOf}: it runs on the date's ISO
     * weekday, was created on or before the date and was not deactivated on or before it (Vietnam dates). So a retired
     * shift still rebuilds its past days, and stops applying from its deactivation day. Once the company rule has
     * started only company shifts count: a weekday none of them covers has no shift. The newest match wins, except that
     * a shift created on {@code date} itself never displaces one still in effect that day: an edited shift stays until
     * midnight when someone has already punched on it, so nobody becomes late by a change made after they arrived.
     */
    public static Optional<TkShift> shiftOn(List<TkShift> shifts, LocalDate date) {
        LocalDate dayBefore = date.minusDays(1);
        return newest(shifts, date, dayBefore, date.getDayOfWeek())
                .or(() -> matching(shifts, date, date, date.getDayOfWeek()).min(BY_CREATION));
    }

    /**
     * The shift that sets the month's standard workload (công chuẩn) on {@code date}: as {@link #shiftOn}, but while the
     * deciding side (company or school) had no shift yet, one created later in the month already counts, so the first
     * month is not cut short. Once it has one, a weekday it left uncovered (switched off, not added yet) stays uncovered.
     * The month the company rule starts in is the company's whole, so every school has the same standard: its days
     * before the start take the company shift that was in effect on the first company day for that weekday.
     */
    public static Optional<TkShift> standardShiftOn(List<TkShift> shifts, LocalDate date) {
        Optional<LocalDate> start = shifts.stream()
                .filter(shift -> shift.isCompany() && shift.getCreatedAt() != null)
                .map(shift -> shift.getCreatedAt().atZoneSameInstant(WorkContextResolver.ZONE).toLocalDate())
                .min(Comparator.naturalOrder())
                .filter(first -> date.isBefore(first) && YearMonth.from(date).equals(YearMonth.from(first)));
        if (start.isPresent()) return newest(shifts, start.get(), start.get(), date.getDayOfWeek());
        return shiftOn(shifts, date)
                // before the company rule starts no company shift has started, so this asks about the school's own
                .or(() -> shifts.stream().anyMatch(shift -> startedBy(shift, date)) ? Optional.empty()
                        : newest(shifts, date, date.withDayOfMonth(date.lengthOfMonth()), date.getDayOfWeek()));
    }

    /** Công chuẩn from {@code from} to {@code to}: the units of each day's {@link #standardShiftOn}. */
    public static BigDecimal standardUnits(List<TkShift> shifts, LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1))
                .flatMap(d -> standardShiftOn(shifts, d).stream())
                .map(TkShift::getWorkUnits)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static final Comparator<TkShift> BY_CREATION = Comparator
            .comparing(TkShift::getCreatedAt, Comparator.nullsFirst(Comparator.<java.time.OffsetDateTime>naturalOrder()))
            .thenComparing(shift -> Boolean.TRUE.equals(shift.getActive()));

    private static Optional<TkShift> newest(List<TkShift> shifts, LocalDate date, LocalDate createdBy, DayOfWeek day) {
        return matching(shifts, date, createdBy, day).max(BY_CREATION);
    }

    private static Stream<TkShift> matching(List<TkShift> shifts, LocalDate date, LocalDate createdBy, DayOfWeek day) {
        boolean company = companyDecides(shifts, date);
        int weekday = day.getValue();
        return shifts.stream()
                .filter(shift -> (shift.isCompany()) == company && inEffect(shift, date, createdBy)
                        && Arrays.asList(shift.getWeekdays()).contains(weekday));
    }

    /** Created on or before {@code date} (Vietnam). */
    public static boolean startedBy(TkShift shift, LocalDate date) {
        return shift.getCreatedAt() == null
                || !shift.getCreatedAt().atZoneSameInstant(WorkContextResolver.ZONE).toLocalDate().isAfter(date);
    }

    private static boolean inEffect(TkShift shift, LocalDate date, LocalDate createdBy) {
        boolean retired = shift.getDeactivatedAt() != null
                && !date.isBefore(LocalDate.ofInstant(shift.getDeactivatedAt(), WorkContextResolver.ZONE));
        return startedBy(shift, createdBy) && !retired;
    }

    /** Whether the company decides {@code date}; see {@link WorkContextResolver#companyRuleOn}. */
    static boolean companyDecides(List<TkShift> shifts, LocalDate date) {
        return shifts.stream().anyMatch(shift -> shift.isCompany() && startedBy(shift, date));
    }
}
