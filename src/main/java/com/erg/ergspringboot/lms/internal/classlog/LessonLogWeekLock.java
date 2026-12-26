package com.erg.ergspringboot.lms.internal.classlog;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Stored confirmations of Phòng đào tạo (V258): append only, the newest event of a week decides whether it is locked. */
@Component
class LessonLogWeekLock {

    static final String APPROVED = "APPROVED";
    static final String REOPEN_REQUESTED = "REOPEN_REQUESTED";
    static final String REOPEN_DECLINED = "REOPEN_DECLINED";
    static final String REOPENED = "REOPENED";

    record Week(String teacherId, String schoolId, LocalDate monday) {}

    record Event(long seq, String action, String actorId, String note, Instant at) {}

    private final JdbcTemplate jdbc;

    LessonLogWeekLock(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    static LocalDate mondayOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Until the transaction ends, no other edit or confirmation of this teacher's week runs: a check stays true while it is acted on. */
    void hold(String tenantId, String teacherId, LocalDate monday) {
        jdbc.queryForList("select 1 from (select pg_advisory_xact_lock(hashtextextended(?, 0))) t", Integer.class,
                "lesson-log-week:" + tenantId + ':' + teacherId + ':' + monday);
    }

    void append(String tenantId, Week week, String action, String actorId, String note, Instant at) {
        jdbc.update("""
                insert into lms_lesson_log_week_events (tenant_id, teacher_user_id, school_id, week_start, action, actor_id, note, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, week.teacherId(), week.schoolId(), week.monday(), action, actorId, note, Timestamp.from(at));
    }

    static boolean locked(List<Event> history) {
        return !history.isEmpty() && !REOPENED.equals(history.getLast().action());
    }

    static boolean reopenRequested(List<Event> history) {
        return !history.isEmpty() && REOPEN_REQUESTED.equals(history.getLast().action());
    }

    /** Events per week, oldest first, of these teachers for the weeks starting {@code from}..{@code to}. */
    Map<Week, List<Event>> history(String tenantId, Collection<String> teacherIds, LocalDate from, LocalDate to) {
        Map<Week, List<Event>> result = new HashMap<>();
        if (teacherIds.isEmpty()) return result;
        List<Object> args = new ArrayList<>(List.of(tenantId, from, to));
        args.addAll(teacherIds);
        jdbc.query("""
                select seq, teacher_user_id, school_id, week_start, action, actor_id, note, created_at
                from lms_lesson_log_week_events
                where tenant_id = ? and week_start between ? and ? and teacher_user_id in (%s)
                order by seq
                """.formatted(String.join(",", Collections.nCopies(teacherIds.size(), "?"))), rs -> {
            result.computeIfAbsent(new Week(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)), k -> new ArrayList<>())
                    .add(new Event(rs.getLong(1), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()));
        }, args.toArray());
        return result;
    }

    Set<Week> lockedWeeks(String tenantId, Collection<String> teacherIds, LocalDate from, LocalDate to) {
        Set<Week> result = new HashSet<>();
        history(tenantId, teacherIds, from, to).forEach((week, events) -> { if (locked(events)) result.add(week); });
        return result;
    }

    /** Weeks whose newest event is an unanswered request, oldest request first; {@code schoolIds} null means every school. */
    Map<Week, Event> openRequests(String tenantId, Collection<String> schoolIds) {
        Map<Week, Event> result = new LinkedHashMap<>();
        if (schoolIds != null && schoolIds.isEmpty()) return result;
        List<Object> args = new ArrayList<>(List.of(tenantId));
        String schools = "";
        if (schoolIds != null) {
            schools = " and r.school_id in (" + String.join(",", Collections.nCopies(schoolIds.size(), "?")) + ")";
            args.addAll(schoolIds);
        }
        jdbc.query("""
                select r.seq, r.teacher_user_id, r.school_id, r.week_start, r.action, r.actor_id, r.note, r.created_at
                from lms_lesson_log_week_events r
                where r.tenant_id = ? and r.action = 'REOPEN_REQUESTED'%s
                  and not exists (select 1 from lms_lesson_log_week_events later
                                  where later.tenant_id = r.tenant_id and later.week_start = r.week_start
                                    and later.teacher_user_id = r.teacher_user_id and later.school_id = r.school_id
                                    and later.seq > r.seq)
                order by r.seq
                """.formatted(schools), rs -> {
            result.put(new Week(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class)),
                    new Event(rs.getLong(1), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()));
        }, args.toArray());
        return result;
    }
}
