package com.erg.ergspringboot.timekeeping.internal.request;

import java.time.Instant;
import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.calendar.TeacherPeriod;
import com.erg.ergspringboot.timekeeping.DayPart;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Teaching periods a leave would leave uncovered (D15: listed only, no substitute assignment). A half-day leave
 * splits at 12:00 Asia/Ho_Chi_Minh: AM = periods starting before noon, PM = the rest.
 */
@Service
public class AffectedPeriodsService {

    private static final LocalTime NOON = LocalTime.NOON;

    private final CalendarReadPort calendar;

    AffectedPeriodsService(CalendarReadPort calendar) {
        this.calendar = calendar;
    }

    public List<TeacherPeriod> affected(String tenantId, String userId, LocalDate from, LocalDate to, DayPart part) {
        return inPart(calendar.teacherPeriods(tenantId, userId, from, to), part);
    }

    public static List<TeacherPeriod> inPart(List<TeacherPeriod> periods, DayPart part) {
        return periods.stream().filter(p -> covers(part, p.start())).toList();
    }

    /** Whether a leave of {@code part} takes a period starting at {@code start}. */
    public static boolean covers(DayPart part, Instant start) {
        return part == DayPart.FULL || (part == DayPart.AM) == morning(start);
    }

    /** The one half-day split: leave parts and school slots must agree on it. */
    public static boolean morning(Instant start) {
        return start.atZone(WorkContextResolver.ZONE).toLocalTime().isBefore(NOON);
    }
}
