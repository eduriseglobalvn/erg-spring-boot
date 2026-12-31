package com.erg.ergspringboot.timekeeping.internal.school;

import com.erg.ergspringboot.timekeeping.internal.request.AffectedPeriodsService;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment.Slot;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Weekly period slots over the dated events of the published timetable. A slot is weekday, half day (starts before
 * noon or not, as half-day leave) and period numbers, never an event id, so it survives a new publication.
 */
public final class SlotTimetable {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private SlotTimetable() {}

    /**
     * One slot per first period number, with the times of its nearest event and the widest block seen. All
     * {@code periods} are one person's at one school.
     */
    public static List<Slot> options(List<TeachingPeriod> periods) {
        Map<String, Slot> slots = new LinkedHashMap<>();
        periods.stream().sorted(Comparator.comparing(TeachingPeriod::start)).forEach(p -> {
            ZonedDateTime start = start(p);
            int weekday = start.getDayOfWeek().getValue();
            String id = weekday + "-" + half(start) + "-" + p.periodStart();
            slots.merge(id, new Slot(id, weekday, p.periodStart(), Math.max(1, p.periodCount()),
                            start.format(HH_MM), p.end().atZone(WorkContextResolver.ZONE).format(HH_MM), p.className(),
                            p.subjectName()),
                    (first, next) -> first.periodCount() >= next.periodCount() ? first : new Slot(first.slotId(),
                            first.weekday(), first.periodNo(), next.periodCount(), first.start(), first.end(),
                            first.className(), first.subjectName()));
        });
        return slots.values().stream().sorted(Comparator.comparingInt(Slot::weekday).thenComparing(Slot::start)
                .thenComparingInt(Slot::periodNo)).toList();
    }

    /** Whether the event is (part of) the slot: same weekday and half, overlapping period numbers. */
    public static boolean matches(Slot slot, TeachingPeriod p) {
        ZonedDateTime start = start(p);
        return start.getDayOfWeek().getValue() == slot.weekday()
                && slot.slotId().contains("-" + half(start) + "-")
                && p.periodStart() < slot.periodNo() + slot.periodCount()
                && slot.periodNo() < p.periodStart() + Math.max(1, p.periodCount());
    }

    private static ZonedDateTime start(TeachingPeriod p) {
        return p.start().atZone(WorkContextResolver.ZONE);
    }

    private static String half(ZonedDateTime start) {
        return AffectedPeriodsService.morning(start.toInstant()) ? "AM" : "PM";
    }
}
