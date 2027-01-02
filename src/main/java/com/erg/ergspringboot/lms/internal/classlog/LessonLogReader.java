package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.curriculum.persistence.CurriculumProgramRow;
import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogAbsentee;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogDay;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogLag;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogPeriod;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogStats;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogStudent;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogWeek;
import com.erg.ergspringboot.lms.internal.classlog.PpctCounter.PeriodKey;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.LessonLogEntry;
import com.erg.ergspringboot.lms.persistence.LessonLogEntryRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubject;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubjectRepository;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Builds the class-log rows (timetable period + saved entry + PPCT + absentees + lesson title) of a set of slots. */
@Component
class LessonLogReader {

    static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** One timetable period with its saved entry (null until the teacher edits or confirms it). */
    record Row(LessonSlot slot, LessonLogEntry entry, LessonLogPeriod period) {}

    /** Students of one period who were not simply present. */
    private record Marks(List<LessonLogAbsentee> absent, List<LessonLogStudent> late) {
        private static final Marks NONE = new Marks(List.of(), List.of());
    }

    private final PpctCounter ppct;
    private final LessonScheduleReadPort schedule;
    private final CurriculumLookup curriculum;
    private final LessonLogEntryRepository entries;
    private final ClassroomRepository classes;
    private final CurriculumSubjectRepository subjects;
    private final LessonLogWeekLock weeks;
    private final JdbcTemplate jdbc;

    LessonLogReader(PpctCounter ppct, LessonScheduleReadPort schedule, CurriculumLookup curriculum, LessonLogEntryRepository entries,
                    ClassroomRepository classes, CurriculumSubjectRepository subjects, LessonLogWeekLock weeks, JdbcTemplate jdbc) {
        this.ppct = ppct;
        this.schedule = schedule;
        this.curriculum = curriculum;
        this.entries = entries;
        this.classes = classes;
        this.subjects = subjects;
        this.weeks = weeks;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Row> rows(String tenantId, List<LessonSlot> slots, Instant now) {
        if (slots.isEmpty()) return List.of();
        CurriculumLookup.Scope kct = curriculum.scope(tenantId);
        Map<PeriodKey, Integer> positions = positions(tenantId, slots, kct);
        Map<String, LessonLogEntry> saved = entries.findByTenantIdAndEventIdIn(tenantId,
                        slots.stream().map(LessonSlot::eventId).distinct().toList()).stream()
                .collect(Collectors.toMap(e -> key(e.getEventId(), e.getPeriodNo()), e -> e, (a, b) -> a));
        Map<String, String> classNames = classes.findAllById(slots.stream().map(LessonSlot::classId).distinct().toList())
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getName, (a, b) -> a));
        Map<String, String> shownSubject = new HashMap<>();
        for (LessonSlot slot : slots) {
            shownSubject.put(slot.eventId(), kct.subjectFor(slot.schoolId(), slot.classId(), slot.subjectId(), slot.levelId(), slot.date()));
        }
        Map<String, String> subjectNames = subjects.findAllById(shownSubject.values().stream().distinct().toList())
                .stream().collect(Collectors.toMap(CurriculumSubject::getId, CurriculumSubject::getName, (a, b) -> a));
        Map<String, Marks> marks = marks(tenantId, slots);
        Map<String, String> teachers = teacherNames(tenantId, slots);
        LocalDate first = slots.stream().map(LessonSlot::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate last = slots.stream().map(LessonSlot::date).max(Comparator.naturalOrder()).orElseThrow();
        Set<String> backfilled = schedule.backfilledEventIds(tenantId, first, last);
        Set<LessonLogWeekLock.Week> lockedWeeks = weeks.lockedWeeks(tenantId,
                slots.stream().flatMap(s -> s.mainTeacherIds().stream()).distinct().toList(), LessonLogWeekLock.mondayOf(first), last);

        List<Row> result = new ArrayList<>();
        for (LessonSlot slot : slots) {
            // highest KCT period, the bound ACTUAL_PERIOD_OUT_OF_RANGE enforces; null when the KCT is not set up
            TreeMap<Integer, CurriculumProgramRow> program = kct.framework(slot.schoolId(), slot.classId(), slot.subjectId(), slot.levelId(), slot.date());
            boolean locked = slot.mainTeacherIds().stream().anyMatch(teacher -> lockedWeeks.contains(
                    new LessonLogWeekLock.Week(teacher, slot.schoolId(), LessonLogWeekLock.mondayOf(slot.date()))));
            Integer kctSize = program.isEmpty() ? null : program.lastKey();
            for (int k = 0; k < slot.periodCount(); k++) {
                int periodNo = slot.periodStart() + k;
                LessonLogEntry entry = saved.get(key(slot.eventId(), (short) periodNo));
                int position = positions.getOrDefault(new PeriodKey(slot.eventId(), periodNo), 1);
                if (kctSize != null) position = Math.min(position, kctSize); // the plan ends with the KCT
                // a confirmed period keeps the number it was confirmed with
                if (entry != null && "CONFIRMED".equals(entry.getStatus())) position = entry.getPpctPeriod();
                int actual = entry == null || followsPlan(entry) ? position : entry.getActualPeriod();
                List<Integer> extra = entry == null ? List.of() : extraPeriods(entry.getExtraPeriods());
                Marks mark = marks.getOrDefault(absentKey(slot.classId(), slot.subjectId(), slot.date(), periodNo), Marks.NONE);
                result.add(new Row(slot, entry, new LessonLogPeriod(slot.eventId(), slot.date(), periodNo, slot.classId(),
                        classNames.getOrDefault(slot.classId(), ""), slot.subjectId(), subjectNames.getOrDefault(shownSubject.get(slot.eventId()), ""),
                        teacherName(slot, teachers),
                        position, actual, lessonTitle(program, actual, extra),
                        mark.absent(), mark.late(),
                        entry == null ? null : entry.getComment(), entry == null ? "PENDING" : entry.getStatus(),
                        entry != null && entry.isLate(), happened(slot, periodNo, now),
                        entry == null ? 0 : entry.getVersion().intValue(), kctSize, extra,
                        backfilled.contains(slot.eventId()), started(slot, slot.periodStart(), now), locked, List.of())));
            }
        }
        result.sort(Comparator.comparing((Row r) -> r.period().date()).thenComparingInt(r -> r.period().periodNo())
                .thenComparing(r -> r.period().className()));
        return result;
    }

    /** Saved (a comment, the attendance) without anybody choosing another lesson than the plan's: the lesson moves with the plan. */
    private static boolean followsPlan(LessonLogEntry entry) {
        return !"CONFIRMED".equals(entry.getStatus()) && entry.getActualPeriod().equals(entry.getPpctPeriod())
                && extraPeriods(entry.getExtraPeriods()).isEmpty();
    }

    /** Highest KCT period of the slot's program, 0 when the KCT is not set up. */
    int frameworkSize(String tenantId, LessonSlot slot) {
        TreeMap<Integer, CurriculumProgramRow> rows = curriculum.scope(tenantId)
                .framework(slot.schoolId(), slot.classId(), slot.subjectId(), slot.levelId(), slot.date());
        return rows.isEmpty() ? 0 : rows.lastKey();
    }

    List<CurriculumProgramRow> frameworkRows(String tenantId, String schoolId, String classId, String subjectId, String levelId, LocalDate date) {
        return List.copyOf(curriculum.scope(tenantId).framework(schoolId, classId, subjectId, levelId, date).values());
    }

    /**
     * The period as it reads after a save: the row's timetable data with the entry's values, the lesson title of its actual
     * period and the current absentees. Replaces re-running the whole week pipeline for the one period that was edited.
     */
    @Transactional(readOnly = true)
    public LessonLogPeriod refreshed(String tenantId, Row row, LessonLogEntry entry) {
        return refreshed(tenantId, row, entry, List.of());
    }

    /** As above, after a save that wrote the attendance of {@code attendancePeriods}. */
    @Transactional(readOnly = true)
    public LessonLogPeriod refreshed(String tenantId, Row row, LessonLogEntry entry, List<Integer> attendancePeriods) {
        LessonLogPeriod p = row.period();
        LessonSlot slot = row.slot();
        List<Integer> extra = extraPeriods(entry.getExtraPeriods());
        String title = lessonTitle(curriculum.scope(tenantId)
                .framework(slot.schoolId(), slot.classId(), slot.subjectId(), slot.levelId(), slot.date()), entry.getActualPeriod(), extra);
        Marks mark = marks(tenantId, List.of(slot))
                .getOrDefault(absentKey(slot.classId(), slot.subjectId(), slot.date(), p.periodNo()), Marks.NONE);
        return new LessonLogPeriod(p.eventId(), p.date(), p.periodNo(), p.classId(), p.className(), p.subjectId(), p.subjectName(),
                p.teacherName(), p.ppctPeriod(), entry.getActualPeriod(), title, mark.absent(), mark.late(),
                entry.getComment(), entry.getStatus(), entry.isLate(), p.happened(),
                entry.getVersion() == null ? 0 : entry.getVersion().intValue(), p.curriculumPeriodCount(), extra, p.backfilled(),
                p.started(), p.locked(), attendancePeriods);
    }

    /** "11,12" to [11, 12]; null or blank is no further lesson. */
    static List<Integer> extraPeriods(String stored) {
        if (stored == null || stored.isBlank()) return List.of();
        return Arrays.stream(stored.split(",")).map(String::trim).map(Integer::valueOf).toList();
    }

    /** Titles of every lesson of the period ("Bai 5; Bai 6"); lessons missing from the KCT are left out, null when none is found. */
    static String lessonTitle(Map<Integer, CurriculumProgramRow> program, int actual, List<Integer> extra) {
        List<Integer> lessons = new ArrayList<>(List.of(actual));
        lessons.addAll(extra);
        String joined = lessons.stream().map(program::get).filter(r -> r != null).map(CurriculumProgramRow::getTitle)
                .collect(Collectors.joining("; "));
        return joined.isEmpty() ? null : joined;
    }

    /**
     * School week of {@code monday}: week 1 is the week (Monday to Sunday) that contains the first day of the school year,
     * or the next one when that day is a Saturday or Sunday (owner 02/01/2027), whenever the school started entering data.
     * Breaks are not subtracted; the week before week 1 is 0.
     */
    static int weekNo(LocalDate yearStart, LocalDate monday) {
        return (int) ChronoUnit.WEEKS.between(PpctCounter.firstMonday(yearStart), monday) + 1;
    }

    /**
     * First day of the school year the week of {@code monday} belongs to: the latest academic year of the school that has
     * started by that week, else 1 September. Without a school, the first day most schools of the tenant share: one school
     * with a later or mistyped date must not move the week number of everybody.
     */
    LocalDate yearStart(String tenantId, String schoolId, LocalDate monday) {
        LocalDate sunday = monday.plusDays(6);
        List<LocalDate> found = jdbc.query("""
                select starts_on from (
                    select distinct on (school_id) starts_on from school_academic_years
                    where tenant_id = ? and (cast(? as varchar) is null or school_id = ?) and starts_on <= ?
                      and status <> 'ARCHIVED'
                    order by school_id, starts_on desc) latest
                group by starts_on order by count(*) desc, starts_on desc limit 1
                """, (rs, i) -> rs.getObject(1, LocalDate.class), tenantId, schoolId, schoolId, sunday);
        if (!found.isEmpty()) return found.get(0);
        return LocalDate.of(Integer.parseInt(CurriculumLookup.academicYear(sunday).substring(0, 4)), 9, 1);
    }

    /**
     * First and last day of the school year holding {@code day}: the latest academic year of the school that has started
     * by then; without one (or without its last day) 1 September to 31 August.
     */
    LocalDate[] yearRange(String tenantId, String schoolId, LocalDate day) {
        List<LocalDate[]> found = jdbc.query("""
                select starts_on, ends_on from school_academic_years
                where tenant_id = ? and school_id = ? and starts_on <= ? and status <> 'ARCHIVED'
                order by starts_on desc limit 1
                """, (rs, i) -> new LocalDate[] {rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class)},
                tenantId, schoolId, day);
        LocalDate start = found.isEmpty()
                ? LocalDate.of(Integer.parseInt(CurriculumLookup.academicYear(day).substring(0, 4)), 9, 1) : found.get(0)[0];
        LocalDate end = found.isEmpty() || found.get(0)[1] == null ? start.plusYears(1).minusDays(1) : found.get(0)[1];
        return new LocalDate[] {start, end};
    }

    /** Days off of the tenant and of {@code schoolIds} between the two days; a school's own day wins over the tenant-wide one. */
    Map<LocalDate, LessonLogDtos.DayOff> daysOff(String tenantId, Collection<String> schoolIds, LocalDate from, LocalDate to) {
        List<Object> args = new ArrayList<>(List.of(tenantId, from, to));
        String schools = "";
        if (!schoolIds.isEmpty()) {
            schools = " or school_id in (" + String.join(",", Collections.nCopies(schoolIds.size(), "?")) + ")";
            args.addAll(schoolIds);
        }
        Map<LocalDate, LessonLogDtos.DayOff> result = new HashMap<>();
        jdbc.query("select holiday_date, name, teaching_action from tk_holidays where tenant_id = ?"
                        + " and holiday_date between ? and ? and (school_id is null" + schools + ")"
                        + " order by holiday_date, school_id nulls first",
                rs -> { result.put(rs.getObject(1, LocalDate.class),
                        new LessonLogDtos.DayOff(rs.getString(2), rs.getString(3))); }, args.toArray());
        return result;
    }

    LessonLogWeek week(LocalDate weekStart, int weekNo, List<Row> rows, String session, String status,
                       Map<LocalDate, LessonLogDtos.DayOff> daysOff, List<LessonLogDtos.LessonLogWeekApproval> approvals) {
        List<LessonLogPeriod> all = rows.stream().map(Row::period).toList();
        Map<LocalDate, String> sessions = new HashMap<>();
        rows.forEach(r -> sessions.putIfAbsent(r.slot().date(), r.slot().session()));
        List<LessonLogDay> days = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            LocalDate date = weekStart.plusDays(d);
            boolean hasAny = all.stream().anyMatch(p -> p.date().equals(date));
            boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (weekend && !hasAny && !daysOff.containsKey(date)) continue;
            List<LessonLogPeriod> periods = all.stream().filter(p -> p.date().equals(date))
                    .filter(p -> session == null || session.equalsIgnoreCase(sessions.get(date)))
                    .filter(p -> status == null || status.equals(p.status())).toList();
            LessonLogDtos.DayOff off = daysOff.get(date);
            days.add(new LessonLogDay(date, sessions.get(date), periods,
                    off == null ? null : off.name(), off == null ? null : off.teachingAction()));
        }
        return new LessonLogWeek(weekStart, weekStart.plusDays(6), weekNo,
                days, stats(all), lagChip(all), approvals);
    }

    static LessonLogStats stats(List<LessonLogPeriod> periods) {
        // a back-filled period counts once the teacher confirms it, never as taught-but-owed
        int taught = (int) periods.stream().filter(p -> p.happened() && (!p.backfilled() || "CONFIRMED".equals(p.status()))).count();
        int confirmed = (int) periods.stream().filter(p -> "CONFIRMED".equals(p.status())).count();
        int pending = (int) periods.stream().filter(LessonLogPeriod::owed).count();
        return new LessonLogStats(taught, confirmed, pending, 0);
    }

    /** The class whose PPCT is furthest ahead of its actual period this week (lag of at least 1), or null. */
    static LessonLogLag lagChip(List<LessonLogPeriod> periods) {
        Map<String, LessonLogLag> worst = new LinkedHashMap<>();
        for (LessonLogPeriod p : periods) {
            int lag = p.ppctPeriod() - p.reachedPeriod();
            LessonLogLag current = worst.get(p.classId());
            if (lag >= 1 && (current == null || current.lag() < lag)) {
                worst.put(p.classId(), new LessonLogLag(p.classId(), p.className(), lag));
            }
        }
        return worst.values().stream().max(Comparator.comparingInt(LessonLogLag::lag)).orElse(null);
    }

    /**
     * A period is over once its end passed. The timetable holds one start/end per event, so the periods of a multi-period
     * event are spread evenly across it (shortcut: use the period template times when minute accuracy matters).
     */
    /** True once the period has begun (a teacher takes attendance during the lesson, so this is earlier than {@link #happened}). */
    static boolean started(LessonSlot slot, int periodNo, Instant now) {
        if (slot.start() == null || slot.end() == null) return false;
        long perPeriod = Duration.between(slot.start(), slot.end()).toMillis() / Math.max(1, slot.periodCount());
        return !slot.start().plusMillis(perPeriod * (periodNo - slot.periodStart())).isAfter(now);
    }

    static boolean happened(LessonSlot slot, int periodNo, Instant now) {
        if (slot.start() == null || slot.end() == null) return false;
        long perPeriod = Duration.between(slot.start(), slot.end()).toMillis() / Math.max(1, slot.periodCount());
        Instant end = slot.start().plusMillis(perPeriod * (periodNo - slot.periodStart() + 1L));
        return !end.isAfter(now);
    }

    /**
     * The back-to-back periods around {@code row} in one class and subject, same day and session, in order: a double lesson,
     * whether the timetable holds it as one event or as one event per period. {@code rows} are one teacher's.
     */
    static List<Row> run(List<Row> rows, Row row) {
        LessonSlot slot = row.slot();
        TreeMap<Integer, Row> same = new TreeMap<>();
        for (Row r : rows) {
            LessonSlot s = r.slot();
            if (s.date().equals(slot.date()) && s.classId().equals(slot.classId()) && Objects.equals(s.subjectId(), slot.subjectId())
                    && Objects.equals(s.session(), slot.session())) {
                same.putIfAbsent(r.period().periodNo(), r);
            }
        }
        int first = row.period().periodNo();
        while (same.containsKey(first - 1)) first--;
        List<Row> run = new ArrayList<>();
        for (int no = first; same.containsKey(no); no++) run.add(same.get(no));
        return run;
    }

    /** Periods of one class, subject and day that already carry attendance, whatever the marks are. */
    Set<Integer> attendedPeriods(String tenantId, LessonSlot slot) {
        return new HashSet<>(jdbc.queryForList("""
                select distinct lesson_index from lms_attendance_records
                where tenant_id = ? and class_id = ? and subject_id = ? and attendance_date = ?
                """, Integer.class, tenantId, slot.classId(), slot.subjectId(), slot.date()));
    }

    /** Status by student of one period; a student without a record is not in the map. */
    Map<String, String> attendanceOf(String tenantId, LessonSlot slot, int periodNo) {
        Map<String, String> statuses = new HashMap<>();
        jdbc.query("""
                select student_id, status from lms_attendance_records
                where tenant_id = ? and class_id = ? and subject_id = ? and attendance_date = ? and lesson_index = ?
                """, rs -> {
            statuses.put(rs.getString("student_id"), rs.getString("status"));
        }, tenantId, slot.classId(), slot.subjectId(), slot.date(), periodNo);
        return statuses;
    }

    static String key(String eventId, Short periodNo) {
        return eventId + '#' + periodNo;
    }

    static Optional<Row> find(List<Row> rows, String eventId, int periodNo) {
        return rows.stream().filter(r -> r.slot().eventId().equals(eventId) && r.period().periodNo() == periodNo).findFirst();
    }

    /** Vietnamese given name: the last word of the full name. */
    static String shortName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "";
        String trimmed = fullName.trim();
        return trimmed.substring(trimmed.lastIndexOf(' ') + 1);
    }

    private static String absentKey(String classId, String subjectId, LocalDate date, int lessonIndex) {
        return classId + "|" + subjectId + "|" + date + "|" + lessonIndex;
    }

    /** PPCT position per period: one count query per school and distinct plan start date. */
    private Map<PeriodKey, Integer> positions(String tenantId, List<LessonSlot> slots, CurriculumLookup.Scope kct) {
        record Plan(String schoolId, LocalDate start) {}
        Map<Plan, List<LessonSlot>> plans = new HashMap<>();
        for (LessonSlot s : slots) {
            plans.computeIfAbsent(new Plan(s.schoolId(), kct.planStart(s.schoolId(), s.subjectId(), s.date())), k -> new ArrayList<>()).add(s);
        }
        Map<PeriodKey, Integer> result = new HashMap<>();
        plans.forEach((plan, own) -> {
            LocalDate last = own.stream().map(LessonSlot::date).max(Comparator.naturalOrder()).orElseThrow();
            Set<LocalDate> off = daysOff(tenantId, plan.schoolId() == null ? List.of() : List.of(plan.schoolId()), plan.start(), last)
                    .entrySet().stream().filter(d -> "CANCEL".equals(d.getValue().teachingAction())).map(Map.Entry::getKey)
                    .collect(Collectors.toSet());
            result.putAll(ppct.positions(tenantId, own.stream().map(LessonSlot::classId).collect(Collectors.toSet()),
                    own.stream().map(LessonSlot::subjectId).collect(Collectors.toSet()), plan.start(), last, off));
        });
        return result;
    }

    /** Main teachers of the slots (filled by the class and teacher queries). */
    private Map<String, String> teacherNames(String tenantId, List<LessonSlot> slots) {
        List<String> ids = slots.stream().flatMap(s -> s.mainTeacherIds().stream()).distinct().toList();
        Map<String, String> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(ids);
        jdbc.query("select id, coalesce(full_name, '') from users where tenant_id = ? and id in ("
                + String.join(",", Collections.nCopies(ids.size(), "?")) + ")",
                rs -> { result.put(rs.getString(1), rs.getString(2)); }, args.toArray());
        return result;
    }

    private static String teacherName(LessonSlot slot, Map<String, String> names) {
        String joined = slot.mainTeacherIds().stream().map(id -> names.getOrDefault(id, "")).filter(n -> !n.isBlank())
                .collect(Collectors.joining(", "));
        return joined.isEmpty() ? null : joined;
    }

    /** Absent (ABSENT or EXCUSED) and late students per class, subject, day and timetable period, from the attendance records. */
    private Map<String, Marks> marks(String tenantId, List<LessonSlot> slots) {
        Collection<String> classIds = slots.stream().map(LessonSlot::classId).distinct().toList();
        LocalDate from = slots.stream().map(LessonSlot::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = slots.stream().map(LessonSlot::date).max(Comparator.naturalOrder()).orElseThrow();
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(classIds);
        args.add(from);
        args.add(to);
        String marks = String.join(",", Collections.nCopies(classIds.size(), "?"));
        Map<String, Marks> result = new HashMap<>();
        jdbc.query("""
                select a.class_id, a.subject_id, a.attendance_date, a.lesson_index, a.status, a.student_id, s.full_name
                from lms_attendance_records a
                join lms_students s on s.tenant_id = a.tenant_id and s.id = a.student_id and not s.preview
                where a.tenant_id = ? and a.class_id in (%s) and a.attendance_date between ? and ?
                  and a.status in ('ABSENT', 'EXCUSED', 'LATE')
                order by s.full_name
                """.formatted(marks), rs -> {
            Marks mark = result.computeIfAbsent(absentKey(rs.getString("class_id"), rs.getString("subject_id"),
                    rs.getObject("attendance_date", LocalDate.class), rs.getInt("lesson_index")), k -> new Marks(new ArrayList<>(), new ArrayList<>()));
            String status = rs.getString("status");
            String name = shortName(rs.getString("full_name"));
            if ("LATE".equals(status)) mark.late().add(new LessonLogStudent(rs.getString("student_id"), name));
            else mark.absent().add(new LessonLogAbsentee(rs.getString("student_id"), name, "EXCUSED".equals(status)));
        }, args.toArray());
        return result;
    }
}
