package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * PPCT (curriculum-plan position) of a timetable period: how many published, non-cancelled periods of the same class
 * and subject lie from the plan start date up to and including that period. A two-period event gives n and n + 1.
 * Owner 02/01/2027: a school that entered its timetable only later in the year had lessons before it too, so the weeks
 * from the plan start to the first timetabled period count with the weekdays of the timetable, without the days off.
 */
@Component
public class PpctCounter {

    /** Identifies one period of one event; an event lasts one day, so the date is implied. */
    public record PeriodKey(String eventId, int periodNo) {}

    /** The busiest of the first timetabled weeks is the pattern of the weeks before: the very first is often a part week. */
    private static final int PATTERN_WEEKS = 3;

    private final LessonScheduleReadPort schedule;

    PpctCounter(LessonScheduleReadPort schedule) {
        this.schedule = schedule;
    }

    /**
     * One query for the whole range; every period of every slot from {@code planStart} to {@code to} is numbered.
     * The plan start date is per (school, subject, year), so callers group by it and call once per start date.
     * It reads on past {@code to}, so the pattern (and with it a period's number) is the same whatever week is asked for.
     */
    public Map<PeriodKey, Integer> positions(String tenantId, Collection<String> classIds, Collection<String> subjectIds,
                                             LocalDate planStart, LocalDate to, Set<LocalDate> daysOff) {
        return number(schedule.publishedSlots(tenantId, classIds, subjectIds, planStart, to.plusWeeks(PATTERN_WEEKS)), planStart, daysOff);
    }

    /** Monday of school week 1: the week holding {@code yearStart}, or the next one when that day is a Saturday or Sunday. */
    static LocalDate firstMonday(LocalDate yearStart) {
        LocalDate monday = yearStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return yearStart.getDayOfWeek().getValue() > DayOfWeek.FRIDAY.getValue() ? monday.plusWeeks(1) : monday;
    }

    /** Periods between the plan start and the first timetabled one; 0 when the timetable begins in school week 1. */
    private static int before(List<LessonSlot> sorted, LocalDate planStart, Set<LocalDate> daysOff) {
        LocalDate first = sorted.getFirst().date();
        LocalDate firstWeek = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (!firstWeek.isAfter(firstMonday(planStart))) return 0;
        int[] pattern = new int[8];
        int busiest = 0;
        for (int week = 0; week < PATTERN_WEEKS; week++) {
            LocalDate monday = firstWeek.plusWeeks(week);
            int[] days = new int[8];
            int total = 0;
            for (LessonSlot slot : sorted) {
                if (slot.date().isBefore(monday) || !slot.date().isBefore(monday.plusWeeks(1))) continue;
                days[slot.date().getDayOfWeek().getValue()] += slot.periodCount();
                total += slot.periodCount();
            }
            if (total > busiest) {
                busiest = total;
                pattern = days;
            }
        }
        int count = 0;
        for (LocalDate day = planStart; day.isBefore(first); day = day.plusDays(1)) {
            if (!daysOff.contains(day)) count += pattern[day.getDayOfWeek().getValue()];
        }
        return count;
    }

    static Map<PeriodKey, Integer> number(List<LessonSlot> slots, LocalDate planStart, Set<LocalDate> daysOff) {
        Map<String, List<LessonSlot>> perClassSubject = new HashMap<>();
        for (LessonSlot slot : slots) {
            perClassSubject.computeIfAbsent(slot.classId() + '\n' + slot.subjectId(), k -> new ArrayList<>()).add(slot);
        }
        Map<PeriodKey, Integer> result = new HashMap<>();
        Comparator<LessonSlot> byTime = Comparator.comparing(LessonSlot::date).thenComparingInt(LessonSlot::periodStart);
        for (List<LessonSlot> group : perClassSubject.values()) {
            group.sort(byTime);
            int position = before(group, planStart, daysOff);
            for (LessonSlot slot : group) {
                for (int k = 0; k < slot.periodCount(); k++) {
                    result.put(new PeriodKey(slot.eventId(), slot.periodStart() + k), ++position);
                }
            }
        }
        return result;
    }
}
