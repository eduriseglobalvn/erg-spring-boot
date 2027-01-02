package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.LessonLogMonthLock;
import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import com.erg.ergspringboot.lms.LmsAcademicRecordOperations;
import com.erg.ergspringboot.lms.LmsAcademicRecordOperations.AttendanceCommand;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogPeriod;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogDtos.LessonLogStats;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogReader.Row;
import com.erg.ergspringboot.lms.persistence.LessonLogChange;
import com.erg.ergspringboot.lms.persistence.LessonLogChangeRepository;
import com.erg.ergspringboot.lms.persistence.LessonLogEntry;
import com.erg.ergspringboot.lms.persistence.LessonLogEntryRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Write side of the electronic class log: edit a period, confirm a week, save attendance and the log together (CBG B4, B5). */
@Service
public class LessonLogCommandUseCase {

    /** {@code seenStatus}: the student's status when the caller opened the period (a student not marked yet shows as PRESENT), or null when not sent. */
    public record AttendanceMark(String studentId, String status, String seenStatus) {
        public AttendanceMark(String studentId, String status) {
            this(studentId, status, null);
        }
    }


    /** Lessons one period may cover; also keeps the stored list within its column. */
    static final int MAX_LESSONS = 10;

    private final LessonScheduleReadPort schedule;
    private final LessonLogReader reader;
    private final LessonLogEntryRepository entries;
    private final LessonLogChangeRepository changes;
    private final LessonLogMonthLock monthLock;
    private final LessonLogWeekLock weeks;
    private final LmsAcademicRecordOperations attendance;
    private final Clock clock;

    public LessonLogCommandUseCase(LessonScheduleReadPort schedule, LessonLogReader reader, LessonLogEntryRepository entries,
                            LessonLogChangeRepository changes, LessonLogMonthLock monthLock, LessonLogWeekLock weeks,
                            LmsAcademicRecordOperations attendance, Clock clock) {
        this.schedule = schedule;
        this.reader = reader;
        this.entries = entries;
        this.changes = changes;
        this.monthLock = monthLock;
        this.weeks = weeks;
        this.attendance = attendance;
        this.clock = clock;
    }

    /** Sets the actual period and comment of one period; creates the entry on the first edit and logs every changed field. */
    @Transactional
    public LessonLogPeriod update(String tenantId, String actorId, String eventId, String date, int periodNo,
                                  int actualPeriod, List<Integer> extraPeriods, String comment, Integer expectedVersion) {
        LocalDate day = LessonLogQueryUseCase.date(date);
        Row row = ownPeriod(tenantId, actorId, eventId, day, periodNo);
        requireLessonStarted(row);
        LessonLogEntry entry = apply(tenantId, actorId, row, actualPeriod, extraPeriods, comment, expectedVersion, false);
        return reader.refreshed(tenantId, row, entry);
    }

    /** Confirms (reports) every happened, unconfirmed period of the week; closed months are skipped and counted. */
    @Transactional
    public LessonLogStats confirmWeek(String tenantId, String actorId, String weekStart) {
        LocalDate monday = LessonLogQueryUseCase.monday(weekStart);
        weeks.hold(tenantId, actorId, monday);
        Instant now = clock.instant();
        List<Row> rows = reader.rows(tenantId, schedule.teacherSlots(tenantId, actorId, monday, monday.plusDays(6)), now);
        boolean sawClosed = false;
        int skippedClosed = 0;
        boolean sawLocked = false;
        boolean confirmedAny = false;
        Map<YearMonth, Boolean> closed = new HashMap<>(); // one lock query per month of the week, not per period
        java.util.Set<Row> confirmedNow = new java.util.HashSet<>();
        for (Row row : rows) {
            LessonLogPeriod p = row.period();
            // confirmed only after it was taught; a week with none taught is a no-op
            if (!p.happened() || "CONFIRMED".equals(p.status())) continue;
            if (p.locked()) {
                sawLocked = true;
                continue;
            }
            if (closed.computeIfAbsent(YearMonth.from(p.date()), month -> monthLock.isClosed(tenantId, month))) {
                sawClosed = true;
                skippedClosed++;
                continue;
            }
            LessonLogEntry entry = row.entry() != null ? row.entry() : newEntry(tenantId, actorId, row);
            entry.setPpctPeriod(p.ppctPeriod()); // as shown to the teacher, kept from now on
            entry.setActualPeriod(p.actualPeriod());
            entry.setStatus("CONFIRMED");
            entry.setConfirmedAt(now);
            entry.setConfirmedBy(actorId);
            entry.setLate(!p.backfilled() && isLate(p.date(), now));
            entries.save(entry);
            confirmedNow.add(row);
            confirmedAny = true;
        }
        if (sawClosed && !confirmedAny) throw LessonLogException.monthClosed();
        if (sawLocked && !confirmedAny) throw LessonLogException.weekLocked();
        entries.flush();
        // The stats follow from the rows already read: the periods just confirmed count as confirmed, no second pipeline run.
        int taught = 0;
        int confirmed = 0;
        for (Row row : rows) {
            LessonLogPeriod p = row.period();
            boolean isConfirmed = "CONFIRMED".equals(p.status()) || confirmedNow.contains(row);
            if (p.happened()) taught++;
            if (isConfirmed) confirmed++;
        }
        return new LessonLogStats(taught, confirmed, (int) rows.stream()
                .filter(r -> r.period().owed() && !confirmedNow.contains(r)).count(), skippedClosed);
    }

    /**
     * Saves the attendance of a period and its actual period/comment in one transaction. Owner 27/12/2026: the attendance
     * is also copied to the later periods of the same double lesson that have none yet; their log stays their own.
     */
    @Transactional
    public LessonLogPeriod saveAttendanceAndLog(String tenantId, String actorId, String eventId, String date, int periodNo,
                                                List<AttendanceMark> records, int actualPeriod, List<Integer> extraPeriods,
                                                String comment, Integer expectedVersion) {
        LocalDate day = LessonLogQueryUseCase.date(date);
        List<Row> rows = ownRows(tenantId, actorId, day);
        Row row = ownPeriod(rows, eventId, periodNo);
        List<Row> run = LessonLogReader.run(rows, row);
        requireLessonStarted(run.getFirst());
        if (monthLock.isClosed(tenantId, YearMonth.from(day))) throw LessonLogException.monthClosed();
        // Validate the log fields first so a bad actual period cannot leave half of the attendance saved.
        checkActual(tenantId, row, actualPeriod, extraPeriods);
        LessonSlot slot = row.slot();
        List<Integer> written = new ArrayList<>();
        if (!records.isEmpty()) {
            // The students must belong to the class (one query), then one insert-on-conflict for the whole period.
            attendance.assertStudentsInClass(tenantId, slot.classId(), records.stream().map(AttendanceMark::studentId).toList());
            requireSeen(reader.attendanceOf(tenantId, slot, periodNo), records);
            attendance.upsertAttendanceBatch(tenantId, actorId, slot.classId(), slot.subjectId(), day.toString(), periodNo,
                    records.stream().map(m -> new LmsAcademicRecordOperations.AttendanceMark(m.studentId(), m.status())).toList());
            written.add(periodNo);
            written.addAll(copyToLaterPeriods(tenantId, actorId, slot, periodNo, run, records));
        }
        // Month lock and actual period were validated above for this same row; the entry is returned, not reloaded.
        LessonLogEntry entry = apply(tenantId, actorId, row, actualPeriod, extraPeriods, comment, expectedVersion, true);
        // Absentees changed with the marks, so they are read again for this one period.
        LessonLogPeriod saved = reader.refreshed(tenantId, row, entry, written);
        // the mark itself is overwritten, so a later correction keeps the earlier absentees here
        if (row.entry() != null && !absentees(row.period()).equals(absentees(saved))) {
            changes.save(change(tenantId, entry, actorId, "absentees", absentees(row.period()), absentees(saved)));
        }
        return saved;
    }

    /**
     * STALE_ATTENDANCE when a mark was changed by someone else (another tab, another device) after the caller read it. A
     * mark that already has the wanted status is no conflict: that is the caller's own save arriving a second time.
     */
    private static void requireSeen(Map<String, String> current, List<AttendanceMark> records) {
        boolean changed = records.stream().filter(m -> m.seenStatus() != null).anyMatch(m -> {
            String now = current.getOrDefault(m.studentId(), "PRESENT");
            return !now.equalsIgnoreCase(m.seenStatus()) && !now.equalsIgnoreCase(m.status());
        });
        if (changed) throw LessonLogException.staleAttendance();
    }

    /** Copies the marks to the periods of {@code run} after {@code periodNo} without attendance; a latecomer is present by then. */
    private List<Integer> copyToLaterPeriods(String tenantId, String actorId, LessonSlot slot, int periodNo, List<Row> run,
                                             List<AttendanceMark> records) {
        List<Integer> later = run.stream().filter(r -> !r.period().locked()).map(r -> r.period().periodNo())
                .filter(no -> no > periodNo).toList();
        if (later.isEmpty()) return List.of();
        Set<Integer> attended = reader.attendedPeriods(tenantId, slot);
        List<Integer> free = later.stream().filter(no -> !attended.contains(no)).toList();
        List<LmsAcademicRecordOperations.AttendanceMark> marks = records.stream()
                .map(m -> new LmsAcademicRecordOperations.AttendanceMark(m.studentId(),
                        "LATE".equalsIgnoreCase(m.status()) ? "PRESENT" : m.status())).toList();
        for (int no : free) {
            attendance.upsertAttendanceBatch(tenantId, actorId, slot.classId(), slot.subjectId(), slot.date().toString(), no, marks);
        }
        return free;
    }

    /** "Minh (P), Khoa (K), An (trễ)", cut to the column. */
    private static String absentees(LessonLogPeriod period) {
        String text = java.util.stream.Stream.concat(
                        period.absentees().stream().map(a -> a.shortName() + (a.excused() ? " (P)" : " (K)")),
                        period.lateStudents().stream().map(s -> s.shortName() + " (trễ)"))
                .collect(java.util.stream.Collectors.joining(", "));
        return text.length() > 500 ? text.substring(0, 499) + "…" : text;
    }

    /** The caller's own MAIN-teacher period, or NOT_TEACHER_OF_PERIOD; WEEK_LOCKED once Phòng đào tạo confirmed the week. */
    private Row ownPeriod(String tenantId, String actorId, String eventId, LocalDate day, int periodNo) {
        weeks.hold(tenantId, actorId, LessonLogWeekLock.mondayOf(day));
        List<LessonSlot> slots = schedule.teacherSlots(tenantId, actorId, day, day).stream()
                .filter(s -> s.eventId().equals(eventId)).toList();
        return ownPeriod(reader.rows(tenantId, slots, clock.instant()), eventId, periodNo);
    }

    /** Every period the caller teaches that day, with the week held; the attendance needs the neighbours of its period too. */
    private List<Row> ownRows(String tenantId, String actorId, LocalDate day) {
        weeks.hold(tenantId, actorId, LessonLogWeekLock.mondayOf(day));
        return reader.rows(tenantId, schedule.teacherSlots(tenantId, actorId, day, day), clock.instant());
    }

    private static Row ownPeriod(List<Row> rows, String eventId, int periodNo) {
        Row row = LessonLogReader.find(rows, eventId, periodNo)
                .orElseThrow(LessonLogException::notTeacherOfPeriod);
        if (row.period().locked()) throw LessonLogException.weekLocked();
        return row;
    }

    /** Owner 16/12/2026 (BUG-124): the log opens when the lesson begins, for every period of its block at once. */
    private static void requireLessonStarted(Row row) {
        if (!row.period().started()) throw LessonLogException.periodNotHappened();
    }

    private void checkActual(String tenantId, Row row, int actualPeriod, List<Integer> extraPeriods) {
        int max = reader.frameworkSize(tenantId, row.slot());
        List<Integer> all = new ArrayList<>(List.of(actualPeriod));
        if (extraPeriods != null) all.addAll(extraPeriods);
        if (all.size() > MAX_LESSONS || all.stream().anyMatch(p -> p == null || p < 1 || (max > 0 && p > max))) {
            throw LessonLogException.actualPeriodOutOfRange(Math.max(max, 1));
        }
    }

    /** The further lessons as stored: ascending, without repeats or the first lesson; null when there is none. */
    static String stored(int actualPeriod, List<Integer> extraPeriods) {
        String joined = extraPeriods.stream().filter(p -> p != actualPeriod).distinct().sorted()
                .map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    /** Applies the edit and returns the entry now in effect; {@code validated} skips the month-lock and actual-period checks already done. */
    private LessonLogEntry apply(String tenantId, String actorId, Row row, int actualPeriod, List<Integer> extraPeriods,
                                 String rawComment, Integer expectedVersion,
                                 boolean validated) {
        LessonLogPeriod p = row.period();
        if (!validated && monthLock.isClosed(tenantId, YearMonth.from(p.date()))) throw LessonLogException.monthClosed();
        if (!validated) checkActual(tenantId, row, actualPeriod, extraPeriods);
        String comment = normalize(rawComment);

        LessonLogEntry entry = row.entry() != null ? row.entry() : newEntry(tenantId, actorId, row);
        boolean isNew = row.entry() == null;
        String oldActual = String.valueOf(p.actualPeriod());
        String oldComment = p.comment();
        boolean actualChanged = actualPeriod != p.actualPeriod();
        boolean commentChanged = !Objects.equals(comment, oldComment);
        // null keeps the further lessons: a client from before several lessons per period (or a queued offline save) omits them
        String oldExtra = entry.getExtraPeriods();
        String extra = extraPeriods == null ? oldExtra : stored(actualPeriod, extraPeriods);
        boolean extraChanged = !Objects.equals(extra, oldExtra);
        // before the version: the same save arriving twice (its first answer got lost) is done, not a conflict
        // the plan may have moved since this was saved; store what the teacher sees
        boolean moved = !entry.getPpctPeriod().equals(p.ppctPeriod()) || !entry.getActualPeriod().equals(p.actualPeriod());
        entry.setPpctPeriod(p.ppctPeriod());
        entry.setActualPeriod(p.actualPeriod());
        if (!isNew && !actualChanged && !commentChanged && !extraChanged) return moved ? entries.saveAndFlush(entry) : entry;
        if (expectedVersion != null && expectedVersion != p.version()) throw LessonLogException.staleVersion();

        entry.setActualPeriod(actualPeriod);
        entry.setExtraPeriods(extra);
        entry.setComment(comment);
        LessonLogEntry saved = entries.saveAndFlush(entry);
        List<LessonLogChange> log = new ArrayList<>();
        if (actualChanged) log.add(change(tenantId, saved, actorId, "actualPeriod", oldActual, String.valueOf(actualPeriod)));
        if (extraChanged) log.add(change(tenantId, saved, actorId, "extraPeriods", oldExtra, extra));
        if (commentChanged) log.add(change(tenantId, saved, actorId, "comment", oldComment, comment));
        changes.saveAll(log);
        return saved;
    }

    private LessonLogEntry newEntry(String tenantId, String actorId, Row row) {
        LessonLogPeriod p = row.period();
        LessonLogEntry entry = new LessonLogEntry();
        entry.setTenantId(tenantId);
        entry.setEventId(p.eventId());
        entry.setLessonDate(p.date());
        entry.setPeriodNo((short) p.periodNo());
        entry.setClassId(p.classId());
        entry.setSubjectId(row.slot().subjectId());
        entry.setTeacherUserId(actorId);
        entry.setPpctPeriod(p.ppctPeriod());
        entry.setActualPeriod(p.actualPeriod());
        return entry;
    }

    private static LessonLogChange change(String tenantId, LessonLogEntry entry, String actorId, String field,
                                          String oldValue, String newValue) {
        LessonLogChange c = new LessonLogChange();
        c.setTenantId(tenantId);
        c.setEntryId(entry.getId());
        c.setActorId(actorId);
        c.setField(field);
        c.setOldValue(oldValue);
        c.setNewValue(newValue);
        return c;
    }

    private static String normalize(String comment) {
        if (comment == null || comment.isBlank()) return null;
        String trimmed = comment.trim();
        if (trimmed.length() > 500) throw new BadRequestException("The comment exceeds 500 characters.");
        return trimmed;
    }

    /** Confirmation is on time until 23:59 of the teaching day (Asia/Ho_Chi_Minh). */
    static boolean isLate(LocalDate lessonDate, Instant confirmedAt) {
        return !confirmedAt.isBefore(lessonDate.plusDays(1).atStartOfDay(LessonLogReader.VIETNAM_ZONE).toInstant());
    }
}
