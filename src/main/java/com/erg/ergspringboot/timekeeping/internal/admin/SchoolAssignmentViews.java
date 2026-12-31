package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolSlot;
import com.erg.ergspringboot.timekeeping.internal.school.SlotTimetable;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment.Slot;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** What the admin reads of assignments: each row as a view, its status, and the published timetable behind them. */
@Component
class SchoolAssignmentViews {

    private static final Logger log = LoggerFactory.getLogger(SchoolAssignmentViews.class);
    static final int WINDOW_DAYS = 28;

    private final TeachingPeriodReadPort timetable;
    private final AdminSupport support;

    SchoolAssignmentViews(TeachingPeriodReadPort timetable, AdminSupport support) {
        this.timetable = timetable;
        this.support = support;
    }

    /** The {@code missing} flags of the rows still running or to come, from the four weeks each one needs. */
    List<SchoolAssignment> of(String tenantId, List<TkSchoolAssignment> rows) {
        LocalDate today = support.today();
        Map<String, String> names = support.names(tenantId,
                rows.stream().map(TkSchoolAssignment::getUserId).collect(Collectors.toSet()));
        Map<String, List<TeachingPeriod>> periods = windows(tenantId,
                rows.stream().filter(a -> isLive(a, today)).toList(), today);
        return rows.stream().map(a -> {
            LocalDate from = later(a.getStartsOn(), today);
            List<TeachingPeriod> own = !isLive(a, today) ? null : periods.get(a.getSchoolId()).stream()
                    .filter(p -> p.teacherUserId().equals(a.getUserId()))
                    .filter(p -> {
                        LocalDate day = LocalDate.ofInstant(p.start(), WorkContextResolver.ZONE);
                        return !day.isBefore(from) && day.isBefore(from.plusDays(WINDOW_DAYS));
                    }).toList();
            return new SchoolAssignment(a.getId(), a.getUserId(), names.get(a.getUserId()), a.getSchoolId(),
                    a.getStartsOn(), a.getEndsOn(), status(a, today), a.getSlots().stream()
                            .map(s -> view(s, own != null && own.stream().noneMatch(p -> SlotTimetable.matches(s, p))))
                            .toList());
        }).toList();
    }

    /** Per school, one read for each run of four-week windows that overlap or touch. */
    Map<String, List<TeachingPeriod>> windows(String tenantId, List<TkSchoolAssignment> live, LocalDate today) {
        Map<String, TreeSet<LocalDate>> starts = new LinkedHashMap<>();
        live.forEach(a -> starts.computeIfAbsent(a.getSchoolId(), s -> new TreeSet<>())
                .add(later(a.getStartsOn(), today)));
        Map<String, List<TeachingPeriod>> periods = new HashMap<>();
        starts.forEach((school, days) -> {
            List<TeachingPeriod> read = new ArrayList<>();
            LocalDate from = days.first();
            LocalDate to = from.plusDays(WINDOW_DAYS - 1);
            for (LocalDate day : days) {
                if (day.isAfter(to.plusDays(1))) {
                    read.addAll(published(tenantId, school, null, from, to));
                    from = day;
                }
                to = day.plusDays(WINDOW_DAYS - 1);
            }
            read.addAll(published(tenantId, school, null, from, to));
            periods.put(school, read);
        });
        return periods;
    }

    static boolean isLive(TkSchoolAssignment a, LocalDate today) {
        return a.getStoppedAt() == null && !a.getEndsOn().isBefore(today);
    }

    /** Whether {@code held} covers a day of {@code row}; a stopped one no longer holds the day it was stopped. */
    static boolean shareADay(TkSchoolAssignment held, TkSchoolAssignment row) {
        LocalDate end = held.getEndsOn();
        if (held.getStoppedAt() != null) {
            LocalDate before = held.getStoppedAt().atZoneSameInstant(WorkContextResolver.ZONE).toLocalDate().minusDays(1);
            if (before.isBefore(end)) end = before;
        }
        return !end.isBefore(held.getStartsOn()) && !row.getStartsOn().isAfter(end)
                && !held.getStartsOn().isAfter(row.getEndsOn());
    }

    static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    static SchoolAssignmentStatus status(TkSchoolAssignment a, LocalDate today) {
        if (a.getStoppedAt() != null) return SchoolAssignmentStatus.STOPPED;
        if (a.getEndsOn().isBefore(today)) return SchoolAssignmentStatus.ENDED;
        return a.getStartsOn().isAfter(today) ? SchoolAssignmentStatus.UPCOMING : SchoolAssignmentStatus.ACTIVE;
    }

    List<Slot> options(String tenantId, String school, String userId, LocalDate from) {
        return SlotTimetable.options(published(tenantId, school, userId, from, from.plusDays(WINDOW_DAYS - 1)));
    }

    List<TeachingPeriod> published(String tenantId, String school, String userId, LocalDate from, LocalDate to) {
        try {
            return timetable.periods(tenantId, from, to, TeachingPeriodReadPort.PUBLISHED, school, userId);
        } catch (RuntimeException ex) {
            log.warn("Timetable read failed for school {}: {}", school, ex.getClass().getSimpleName());
            throw TeacherPeriodReader.scheduleUnavailable();
        }
    }

    static SchoolSlot view(Slot s, boolean missing) {
        return new SchoolSlot(s.slotId(), s.weekday(), s.start(), s.end(), s.className(), s.subjectName(), missing);
    }
}
