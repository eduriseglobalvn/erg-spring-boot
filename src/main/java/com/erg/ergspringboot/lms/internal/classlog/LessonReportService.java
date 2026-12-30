package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.lms.LessonReportNotifier;
import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonReportCell;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonReportMatrix;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonReportRow;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonReportStats;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonReportTeacher;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogWeekLock.Week;
import com.erg.ergspringboot.lms.persistence.LessonLogEntry;
import com.erg.ergspringboot.lms.persistence.LessonLogEntryRepository;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who has (not) confirmed the class log of the periods they taught (CBG B7): the tracking matrix and the reminders. */
@Service
public class LessonReportService {

    private static final Logger log = LoggerFactory.getLogger(LessonReportService.class);

    private final LessonScheduleReadPort schedule;
    private final LessonLogEntryRepository entries;
    private final UserDirectoryPort users;
    private final LessonReportNotifier notifier;
    private final LessonLogWeekLock weeks;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public LessonReportService(LessonScheduleReadPort schedule, LessonLogEntryRepository entries, UserDirectoryPort users,
                               LessonReportNotifier notifier, LessonLogWeekLock weeks, JdbcTemplate jdbc, Clock clock) {
        this.schedule = schedule;
        this.entries = entries;
        this.users = users;
        this.notifier = notifier;
        this.weeks = weeks;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** One taught (ended) period of one MAIN teacher with its confirmation state. */
    record Taught(String teacherId, String schoolId, LocalDate date, boolean confirmed, boolean late) {}

    /**
     * Teacher (per school) x day grid of a Monday-Sunday week. A day with no taught period is NONE; with a taught, unconfirmed period it
     * is MISSING once the day is over (today it is still NONE: the deadline is 23:59); else LATE if any confirmation was late.
     * {@code allowedSchools} null means every school.
     */
    @Transactional(readOnly = true)
    public LessonReportMatrix matrix(String tenantId, String weekStart, String schoolId, String subjectId,
                                     Collection<String> allowedSchools) {
        LocalDate monday = LessonLogQueryUseCase.monday(weekStart);
        LocalDate sunday = monday.plusDays(6);
        List<LessonSlot> slots = schedule.publishedWeekSlots(tenantId, monday, sunday, schools(schoolId, allowedSchools), subjectId);
        List<Taught> taught = taught(tenantId, monday, sunday, slots);
        LocalDate today = today();
        Map<Week, Map<LocalDate, List<Taught>>> byTeacher = new HashMap<>();
        Set<LocalDate> daysWithClass = new TreeSet<>();
        for (Taught t : taught) {
            byTeacher.computeIfAbsent(new Week(t.teacherId(), t.schoolId(), monday), k -> new HashMap<>())
                    .computeIfAbsent(t.date(), k -> new ArrayList<>()).add(t);
            daysWithClass.add(t.date());
        }
        List<LocalDate> days = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            LocalDate date = monday.plusDays(d);
            boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (!weekend || daysWithClass.contains(date)) days.add(date);
        }
        Set<String> teacherIds = slots.stream().flatMap(s -> s.mainTeacherIds().stream()).collect(Collectors.toSet());
        Set<Week> locked = weeks.lockedWeeks(tenantId, teacherIds, monday, monday);
        Map<String, String> names = teacherIds.isEmpty() ? Map.of()
                : users.findByTenantIdAndIds(tenantId, teacherIds).stream()
                        .collect(Collectors.toMap(UserAccountProjection::id, UserAccountProjection::fullName, (a, b) -> a));
        Map<String, String> schoolNames = schoolNames(jdbc, tenantId, taught.stream().map(Taught::schoolId).collect(Collectors.toSet()));
        int onTime = 0;
        int late = 0;
        int missing = 0;
        List<LessonReportRow> rows = new ArrayList<>();
        for (var teacher : byTeacher.entrySet()) {
            List<LessonReportCell> cells = new ArrayList<>();
            for (LocalDate date : days) {
                List<Taught> day = teacher.getValue().getOrDefault(date, List.of());
                String state = state(day, date, today);
                int periods = day.size();
                switch (state) {
                    case "ON_TIME" -> onTime += periods;
                    case "LATE" -> late += periods;
                    case "MISSING" -> missing += periods;
                    default -> { }
                }
                cells.add(new LessonReportCell(date, state, periods));
            }
            Week week = teacher.getKey();
            rows.add(new LessonReportRow(week.teacherId(), names.getOrDefault(week.teacherId(), ""), week.schoolId(),
                    schoolNames.getOrDefault(week.schoolId(), ""), locked.contains(week), cells));
        }
        rows.sort(Comparator.comparing(LessonReportRow::schoolName).thenComparing(LessonReportRow::teacherName));
        int schools = (int) taught.stream().map(Taught::schoolId).distinct().count();
        int teachers = (int) taught.stream().map(Taught::teacherId).distinct().count();
        return new LessonReportMatrix(monday, days,
                new LessonReportStats(taught.size(), teachers, schools, onTime, late, missing), rows,
                teacherIds.stream().map(id -> new LessonReportTeacher(id, names.getOrDefault(id, "")))
                        .sorted(Comparator.comparing(LessonReportTeacher::teacherName)).toList());
    }

    static String state(List<Taught> day, LocalDate date, LocalDate today) {
        if (day.isEmpty()) return "NONE";
        if (day.stream().anyMatch(t -> !t.confirmed())) return date.isBefore(today) ? "MISSING" : "NONE";
        return day.stream().anyMatch(Taught::late) ? "LATE" : "ON_TIME";
    }

    /** Teacher id to the number of ended, unconfirmed periods within the days from..to (only past days count). */
    @Transactional(readOnly = true)
    public Map<String, Integer> unconfirmedByTeacher(String tenantId, LocalDate from, LocalDate to, Collection<String> allowedSchools) {
        LocalDate last = to.isBefore(today()) ? to : today().minusDays(1);
        Map<String, Integer> result = new TreeMap<>();
        if (last.isBefore(from)) return result;
        for (Taught t : taught(tenantId, from, last, schedule.publishedWeekSlots(tenantId, from, last, allowedSchools, null))) {
            if (!t.confirmed()) result.merge(t.teacherId(), 1, Integer::sum);
        }
        return result;
    }

    /** Manual reminder: only teachers of the tenant (and of the caller's schools) who still owe periods of the last 30 days. */
    public int remind(String tenantId, String actorUserId, Collection<String> teacherIds, Collection<String> allowedSchools) {
        LocalDate today = today();
        Map<String, Integer> owed = unconfirmedByTeacher(tenantId, today.minusDays(30), today.minusDays(1), allowedSchools);
        int sent = 0;
        for (String teacherId : new HashSet<>(teacherIds)) {
            Integer count = owed.get(teacherId);
            if (count != null && send(tenantId, actorUserId, "lesson-report-manual:" + teacherId + ":" + today, teacherId,
                    "Nhắc báo giảng", "Bạn còn " + count + " tiết đã dạy chưa xác nhận trong sổ đầu bài.")) sent++;
        }
        return sent;
    }

    boolean send(String tenantId, String actorUserId, String dedupeKey, String teacherId, String title, String body) {
        try {
            notifier.remind(tenantId, actorUserId, dedupeKey, teacherId, title, body);
            return true;
        } catch (RuntimeException ex) {
            log.warn("Lesson report reminder failed for user {}: {}", teacherId, ex.getClass().getSimpleName());
            return false;
        }
    }

    /** Tenants with classes, for the scheduled job (call under the maintenance tenant context). */
    List<String> tenantIds() {
        return jdbc.queryForList("select distinct tenant_id from academic_classes", String.class);
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(LessonLogReader.VIETNAM_ZONE));
    }

    private List<Taught> taught(String tenantId, LocalDate from, LocalDate to, List<LessonSlot> slots) {
        if (slots.isEmpty()) return List.of();
        Map<String, LessonLogEntry> saved = new HashMap<>();
        eventIdChunks(slots).forEach(chunk -> entries.findByTenantIdAndEventIdIn(tenantId, chunk)
                .forEach(e -> saved.putIfAbsent(LessonLogReader.key(e.getEventId(), e.getPeriodNo()), e)));
        var now = clock.instant();
        Set<String> backfilled = schedule.backfilledEventIds(tenantId, from, to);
        List<Taught> result = new ArrayList<>();
        for (LessonSlot slot : slots) {
            for (int k = 0; k < slot.periodCount(); k++) {
                int periodNo = slot.periodStart() + k;
                if (!LessonLogReader.happened(slot, periodNo, now)) continue;
                LessonLogEntry entry = saved.get(LessonLogReader.key(slot.eventId(), (short) periodNo));
                boolean confirmed = entry != null && "CONFIRMED".equals(entry.getStatus());
                // entered into the timetable after its day: not owed, and it shows only once the teacher confirms it
                if (!confirmed && backfilled.contains(slot.eventId())) continue;
                for (String teacher : slot.mainTeacherIds()) {
                    result.add(new Taught(teacher, slot.schoolId(), slot.date(), confirmed,
                            confirmed && entry.isLate() && !backfilled.contains(slot.eventId())));
                }
            }
        }
        return result;
    }

    /** The school filter pushed into SQL: the requested school within the allowed ones; null when unrestricted. */
    static Collection<String> schools(String schoolId, Collection<String> allowedSchools) {
        if (schoolId == null) return allowedSchools;
        return allowedSchools == null || allowedSchools.contains(schoolId) ? List.of(schoolId) : List.of();
    }

    /** Event ids in lists of at most 1,000: a 30-day reminder spans more events than PostgreSQL's 32,767 bind parameters. */
    static List<List<String>> eventIdChunks(List<LessonSlot> slots) {
        List<String> ids = slots.stream().map(LessonSlot::eventId).distinct().toList();
        List<List<String>> chunks = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += 1_000) chunks.add(ids.subList(i, Math.min(ids.size(), i + 1_000)));
        return chunks;
    }

    static Map<String, String> schoolNames(JdbcTemplate jdbc, String tenantId, Set<String> schoolIds) {
        Map<String, String> result = new HashMap<>();
        List<String> ids = schoolIds.stream().filter(Objects::nonNull).toList();
        if (ids.isEmpty()) return result;
        String in = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        List<Object> args = new ArrayList<>(List.of(tenantId));
        args.addAll(ids);
        jdbc.query("select id, name from education_units where tenant_id = ? and id in (" + in + ")",
                rs -> { result.put(rs.getString(1), rs.getString(2)); }, args.toArray());
        return result;
    }
}
