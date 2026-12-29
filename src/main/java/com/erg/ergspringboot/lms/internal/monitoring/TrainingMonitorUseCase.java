package com.erg.ergspringboot.lms.internal.monitoring;

import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import com.erg.ergspringboot.lms.internal.classlog.LessonReportService;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorClass;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorHour;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorLive;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorPeriod;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorRules;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorStudent;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorTeacher;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorWeek;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.MonitorUnit;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.TrainingMonitor;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Due;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.LogEntry;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Roll;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.School;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.SchoolClass;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Scope;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.Sitting;
import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorReader.StudentTopic;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Giám sát đào tạo": the last full weeks of every school, or of every class of one school, as counts. The running week is left
 * out because its work is not due yet, which would make every school look worse on a Monday than on a Friday.
 */
@Service
class TrainingMonitorUseCase {

    static final int MAX_WEEKS = 12;
    private static final int MIN_WEEKS = 4;
    private static final int MAX_TOPICS = 12;
    private static final int MAX_STUDENTS = 200;
    private static final int MAX_TEACHERS = 500;
    private static final int LOWEST_CLASSES = 8;
    private static final int REPORT_DAYS = 30;
    /** The GraphQL request gives up after five seconds; this stops the query on the database as well. */
    private static final int TIMEOUT_SECONDS = 10;
    private static final Duration ACTIVE_WITHIN = Duration.ofMinutes(10);

    private final TrainingMonitorReader reader;
    private final LessonScheduleReadPort schedule;
    private final LessonReportService reports;
    private final UserDirectoryPort users;
    private final Clock clock;

    TrainingMonitorUseCase(TrainingMonitorReader reader, LessonScheduleReadPort schedule, LessonReportService reports,
                           UserDirectoryPort users, Clock clock) {
        this.reader = reader;
        this.schedule = schedule;
        this.reports = reports;
        this.users = users;
        this.clock = clock;
    }

    /** {@code allowedSchools} null means every school; {@code schoolId} null means one unit per school. */
    @Transactional(readOnly = true, timeout = TIMEOUT_SECONDS)
    @Cacheable(cacheNames = TrainingMonitorCache.NAME, sync = true,
            key = "{#tenantId, #schoolId, #weeks, #allowedSchools == null ? null : new java.util.TreeSet(#allowedSchools)}")
    public TrainingMonitor monitor(String tenantId, String schoolId, Integer weeks, Collection<String> allowedSchools) {
        int shown = Math.clamp(weeks == null ? MAX_WEEKS : weeks, MIN_WEEKS, MAX_WEEKS);
        LocalDate today = LocalDate.now(clock.withZone(TrainingMonitorReader.VIETNAM_ZONE));
        LocalDate end = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(1);
        LocalDate start = end.plusDays(1).minusWeeks(shown);
        int lead = StudentSigns.WINDOW - 1; // the first week shown also needs the three weeks before it for its signs
        Collection<String> schoolIds = schoolId == null ? allowedSchools : List.of(schoolId);
        Scope read = new Scope(tenantId, schoolIds, start.minusWeeks(lead), end);
        Scope window = new Scope(tenantId, schoolIds, start, end);
        Scope lastWeek = new Scope(tenantId, schoolIds, end.minusDays(6), end);

        List<School> schools = reader.schools(read);
        if (schoolId != null && schools.isEmpty()) throw new ResourceNotFoundException("School not found.");
        List<SchoolClass> classes = reader.classes(read);
        List<Roll> roll = reader.roll(window);
        Map<String, StudentSigns> signs = new HashMap<>();
        for (Roll student : roll) if (!student.left()) signs.put(student.id(), new StudentSigns(shown + lead));
        List<Due> due = reader.due(read);
        WorkLedger ledger = new WorkLedger(due, roll, signs, lead);
        reader.work(read, due, roll, ledger);
        List<StudentTopic> studentTopics = ledger.finish();
        reader.attendance(read, signs);

        boolean perClass = schoolId != null;
        Map<String, UnitTally> units = new LinkedHashMap<>();
        Map<String, UnitTally> byClass = new LinkedHashMap<>();
        Map<String, School> schoolById = schools.stream().collect(Collectors.toMap(School::id, Function.identity()));
        for (SchoolClass c : classes) if (schoolById.containsKey(c.schoolId())) byClass.put(c.id(), new UnitTally(shown));
        if (perClass) units.putAll(byClass);
        else schools.forEach(s -> units.put(s.id(), new UnitTally(shown)));

        Map<String, String> tiers = reader.tiers(read);
        List<Roll> needing = new ArrayList<>();
        int last = shown + lead - 1;
        for (Roll student : roll) {
            for (UnitTally unit : tallies(perClass, units, byClass, student.schoolId(), student.classId())) {
                unit.student(student, signs.get(student.id()), lead, tiers.get(student.id()), start, end);
            }
            if (!student.left() && signs.get(student.id()).needsAttention(last)) needing.add(student);
        }
        lessons(window, lastWeek, byClass, classes, units, perClass);

        Map<String, Integer> assignments = reader.assignmentsByClass(lastWeek);
        Map<String, Integer> questions = reader.openQuestionsByClass(read);
        Map<String, Integer> behind = periodsBehind(window);
        for (SchoolClass c : classes) {
            for (UnitTally unit : tallies(perClass, units, byClass, c.schoolId(), c.id())) {
                unit.schoolClass(c, assignments.getOrDefault(c.id(), 0), questions.getOrDefault(c.id(), 0), behind.get(c.id()));
            }
        }

        Map<String, String> topicNames = topTopics(studentTopics);
        List<String> topicKeys = List.copyOf(topicNames.keySet());
        Map<String, Roll> rollById = roll.stream().collect(Collectors.toMap(Roll::id, Function.identity()));
        for (StudentTopic row : studentTopics) {
            int index = topicKeys.indexOf(row.key());
            Roll student = rollById.get(row.studentId());
            if (index < 0 || student == null) continue;
            UnitTally unit = units.get(perClass ? student.classId() : student.schoolId());
            if (unit != null) unit.topic(index, topicKeys.size(), row);
        }

        Map<String, SchoolClass> classById = classes.stream().collect(Collectors.toMap(SchoolClass::id, Function.identity()));
        List<MonitorUnit> rows = new ArrayList<>();
        units.forEach((id, tally) -> {
            SchoolClass c = perClass ? classById.get(id) : null;
            School school = schoolById.get(c == null ? id : c.schoolId());
            rows.add(tally.unit(id, c == null ? school.name() : c.name(), school, topicKeys.size()));
        });
        return new TrainingMonitor(periods(start, shown), List.copyOf(topicNames.values()), rows, lowest(byClass, classById, schoolById),
                students(needing, signs, last, classById, schoolById), needing.size(),
                teachers(read, schoolIds, today, byClass), live(new Scope(tenantId, schoolIds, today, today)), rules());
    }

    private static List<UnitTally> tallies(boolean perClass, Map<String, UnitTally> units, Map<String, UnitTally> byClass,
                                           String schoolId, String classId) {
        List<UnitTally> found = new ArrayList<>(2);
        UnitTally own = classId == null ? null : byClass.get(classId);
        if (own != null) found.add(own);
        UnitTally school = perClass ? null : units.get(schoolId);
        if (school != null) found.add(school);
        return found;
    }

    /** Taught periods, periods confirmed on time and periods of the last week without attendance. */
    private void lessons(Scope window, Scope lastWeek, Map<String, UnitTally> byClass, List<SchoolClass> classes,
                         Map<String, UnitTally> units, boolean perClass) {
        List<LessonSlot> slots = schedule.publishedWeekSlots(window.tenantId(), window.from(), window.to(), window.schoolIds(), null);
        if (slots.isEmpty()) return;
        Map<String, Boolean> confirmed = reader.confirmedLessons(window);
        Set<String> attended = reader.attendedLessons(lastWeek);
        // entered into the timetable after the day itself: nobody could report it, so it is not owed (as in the report matrix)
        Set<String> backfilled = schedule.backfilledEventIds(window.tenantId(), window.from(), window.to());
        for (LessonSlot slot : slots) {
            int week = (int) (ChronoUnit.DAYS.between(window.from(), slot.date()) / 7);
            boolean late = backfilled.contains(slot.eventId());
            for (int k = 0; k < slot.periodCount(); k++) {
                int period = slot.periodStart() + k;
                Boolean lateEntry = confirmed.get(slot.eventId() + '#' + period);
                if (late && lateEntry == null) continue;
                boolean unmarked = !slot.date().isBefore(lastWeek.from())
                        && !attended.contains(slot.classId() + '|' + slot.subjectId() + '|' + slot.date() + '|' + period);
                for (UnitTally unit : tallies(perClass, units, byClass, slot.schoolId(), slot.classId())) {
                    unit.lesson(week, lateEntry != null && (late || !lateEntry), unmarked);
                }
            }
        }
    }

    /** Periods the class is behind its plan in its slowest subject; no entry without a class log. */
    private Map<String, Integer> periodsBehind(Scope window) {
        Map<String, Integer> behind = new HashMap<>();
        for (LogEntry entry : reader.latestLog(window)) {
            behind.merge(entry.classId(), Math.max(0, entry.planned() - entry.reached()), Math::max);
        }
        return behind;
    }

    /** Key and name of the topics most students worked on, the most common first. */
    static Map<String, String> topTopics(List<StudentTopic> rows) {
        Map<String, Integer> students = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        rows.forEach(r -> {
            students.merge(r.key(), 1, Integer::sum);
            names.merge(r.key(), r.name(), (a, b) -> a.compareTo(b) <= 0 ? a : b);
        });
        Map<String, String> top = new LinkedHashMap<>();
        students.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX_TOPICS).forEach(e -> top.put(e.getKey(), names.get(e.getKey())));
        return top;
    }

    private static List<MonitorClass> lowest(Map<String, UnitTally> byClass, Map<String, SchoolClass> classById, Map<String, School> schools) {
        List<MonitorClass> scored = new ArrayList<>();
        byClass.forEach((id, tally) -> {
            SchoolClass c = classById.get(id);
            var week = tally.lastWeek();
            if (week.scored() > 0) scored.add(new MonitorClass(id, c.name(), c.schoolId(), schools.get(c.schoolId()).name(), week));
        });
        return scored.stream().sorted(Comparator.comparingDouble(c -> c.week().scoreSum() / c.week().scored())).limit(LOWEST_CLASSES).toList();
    }

    private static List<MonitorStudent> students(List<Roll> needing, Map<String, StudentSigns> signs, int week,
                                                 Map<String, SchoolClass> classes, Map<String, School> schools) {
        Comparator<Roll> worst = Comparator.<Roll>comparingInt(r -> -signs.get(r.id()).signs(week))
                .thenComparingInt(r -> -signs.get(r.id()).idleWeeks(week))
                .thenComparingDouble(r -> -java.util.Objects.requireNonNullElse(signs.get(r.id()).absencePercent(week), 0d))
                .thenComparing(Roll::name, Comparator.nullsLast(Comparator.naturalOrder()));
        return needing.stream().sorted(worst).limit(MAX_STUDENTS).map(r -> {
            StudentSigns s = signs.get(r.id());
            SchoolClass c = r.classId() == null ? null : classes.get(r.classId());
            School school = schools.get(r.schoolId());
            return new MonitorStudent(r.id(), r.name(), r.classId(), c == null ? null : c.name(), r.schoolId(),
                    school == null ? null : school.name(), s.absencePercent(week), s.idleWeeks(week), s.recentAverage(week),
                    s.absentOften(week), s.idle(week), s.lowScore(week));
        }).toList();
    }

    /** Teachers in charge of a class or owing lesson reports of the last 30 days (the count the "Nhắc" button uses), those who owe most first. */
    private List<MonitorTeacher> teachers(Scope scope, Collection<String> schoolIds, LocalDate today, Map<String, UnitTally> byClass) {
        Map<String, Integer> owed = reports.unconfirmedByTeacher(scope.tenantId(), today.minusDays(REPORT_DAYS), today.minusDays(1), schoolIds);
        Map<String, List<UnitTally>> inCharge = new HashMap<>();
        reader.classesByTeacher(scope).forEach((teacher, classIds) -> {
            List<UnitTally> own = classIds.stream().map(byClass::get).filter(Objects::nonNull).toList();
            if (!own.isEmpty()) inCharge.put(teacher, own);
        });
        Set<String> ids = new HashSet<>(owed.keySet());
        ids.addAll(inCharge.keySet());
        if (ids.isEmpty()) return List.of();
        Map<String, String> names = users.findByTenantIdAndIds(scope.tenantId(), List.copyOf(ids)).stream()
                .collect(Collectors.toMap(UserAccountProjection::id, UserAccountProjection::fullName, (a, b) -> a));
        return ids.stream().map(id -> {
            List<UnitTally> own = inCharge.getOrDefault(id, List.of());
            List<MonitorWeek> weeks = own.stream().map(UnitTally::lastWeek).toList();
            return new MonitorTeacher(id, names.getOrDefault(id, ""), owed.getOrDefault(id, 0), own.size(),
                    own.stream().mapToInt(UnitTally::students).sum(), weeks.stream().mapToInt(MonitorWeek::assigned).sum(),
                    weeks.stream().mapToInt(MonitorWeek::done).sum(), weeks.stream().mapToDouble(MonitorWeek::scoreSum).sum(),
                    weeks.stream().mapToInt(MonitorWeek::scored).sum());
        }).sorted(Comparator.comparingInt(MonitorTeacher::missingReports).reversed().thenComparing(MonitorTeacher::name)).limit(MAX_TEACHERS).toList();
    }

    /** Students working right now, and students at work in each hour of today up to now. */
    private MonitorLive live(Scope today) {
        OffsetDateTime now = OffsetDateTime.now(clock.withZone(TrainingMonitorReader.VIETNAM_ZONE));
        Set<String> active = new HashSet<>();
        List<Set<String>> hours = new ArrayList<>();
        for (int h = 0; h <= now.getHour(); h++) hours.add(new HashSet<>());
        for (Sitting sitting : reader.sittings(today)) {
            if (sitting.open() && sitting.to().isAfter(now.minus(ACTIVE_WITHIN))) active.add(sitting.studentId());
            int from = sitting.from().atZoneSameInstant(TrainingMonitorReader.VIETNAM_ZONE).getHour();
            var to = sitting.to().atZoneSameInstant(TrainingMonitorReader.VIETNAM_ZONE);
            int until = to.toLocalDate().isAfter(now.toLocalDate()) ? now.getHour() : Math.min(to.getHour(), now.getHour());
            for (int h = from; h <= until; h++) hours.get(h).add(sitting.studentId());
        }
        List<MonitorHour> perHour = new ArrayList<>();
        for (int h = 0; h < hours.size(); h++) perHour.add(new MonitorHour(h, hours.get(h).size()));
        return new MonitorLive(active.size(), now.toString(), perHour);
    }

    private static List<MonitorPeriod> periods(LocalDate start, int weeks) {
        List<MonitorPeriod> periods = new ArrayList<>();
        for (int w = 0; w < weeks; w++) periods.add(new MonitorPeriod(start.plusWeeks(w), start.plusWeeks(w).plusDays(6)));
        return periods;
    }

    private static MonitorRules rules() {
        return new MonitorRules(StudentSigns.GOOD_PERCENT, StudentSigns.WEAK_PERCENT, StudentSigns.ABSENCE_PERCENT,
                StudentSigns.ABSENCE_MINIMUM, StudentSigns.IDLE_WEEKS, StudentSigns.SIGNS_NEEDED, StudentSigns.WINDOW);
    }
}
