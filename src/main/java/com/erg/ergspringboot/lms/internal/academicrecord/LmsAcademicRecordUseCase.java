package com.erg.ergspringboot.lms.internal.academicrecord;

import static com.erg.ergspringboot.lms.LmsAcademicRecordResponses.*;
import static com.erg.ergspringboot.lms.LmsAcademicRecordOperations.*;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.SyncConflictException;
import com.erg.ergspringboot.lms.internal.classlog.LessonLogException;
import com.erg.ergspringboot.lms.LmsAcademicRecordOperations;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.common.response.sync.SyncMutationResponses.ConflictPayload;
import com.erg.ergspringboot.platform.sync.LmsSyncOperationService;
import com.erg.ergspringboot.utils.IdGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LmsAcademicRecordUseCase implements LmsAcademicRecordOperations {
    static final int MAX_ATTENDANCE_ROWS = 20_000;
    private static final Set<String> ATTENDANCE_STATUSES = Set.of("PRESENT", "ABSENT", "LATE", "EXCUSED");
    private static final Set<String> GRADE_KINDS = Set.of("TOPIC", "QUIZ", "OFFLINE");

    private final JdbcTemplate jdbc;
    private final LmsSyncOperationService sync;
    private final LmsReadCacheInvalidator caches;
    private final AttendanceBatchWriter batch;

    public LmsAcademicRecordUseCase(JdbcTemplate jdbc) {
        this(jdbc, (LmsSyncOperationService) null, (LmsReadCacheInvalidator) null);
    }

    @Autowired
    public LmsAcademicRecordUseCase(JdbcTemplate jdbc, ObjectProvider<LmsSyncOperationService> sync,
                                    ObjectProvider<LmsReadCacheInvalidator> caches) {
        this(jdbc, sync == null ? null : sync.getIfAvailable(), caches == null ? null : caches.getIfAvailable());
    }

    private LmsAcademicRecordUseCase(JdbcTemplate jdbc, LmsSyncOperationService sync, LmsReadCacheInvalidator caches) {
        this.jdbc = jdbc;
        this.sync = sync;
        this.caches = caches;
        this.batch = new AttendanceBatchWriter(jdbc);
    }

    @Cacheable(cacheNames = "lmsAttendanceWorkspace", sync = true, key = "{#tenantId, #classId, #subjectId, #fromValue, #toValue}")
    @Transactional(readOnly = true)
    public AttendanceWorkspaceResponse attendanceWorkspace(String tenantId, String classId, String subjectId,
                                                            String fromValue, String toValue) {
        LocalDate from = date(fromValue, "from");
        LocalDate to = date(toValue, "to");
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 93) {
            throw new BadRequestException("Attendance range must be ordered and no longer than 93 days.");
        }
        List<AttendanceRecordResponse> records = jdbc.query("""
                select id, student_id, subject_id, attendance_date, lesson_index, status, version, updated_at
                from lms_attendance_records
                where tenant_id = ? and class_id = ? and subject_id = ? and attendance_date between ? and ?
                order by attendance_date, lesson_index, student_id
                limit ?
                """, (rs, row) -> new AttendanceRecordResponse(
                rs.getString("id"), rs.getString("student_id"), rs.getString("subject_id"),
                rs.getObject("attendance_date", LocalDate.class).toString(), rs.getInt("lesson_index"),
                rs.getString("status"), rs.getInt("version"), rs.getObject("updated_at", OffsetDateTime.class)
        ), tenantId, required(classId, "classId", 36), required(subjectId, "subjectId", 100), from, to, MAX_ATTENDANCE_ROWS + 1);
        if (records.size() > MAX_ATTENDANCE_ROWS) {
            throw com.erg.ergspringboot.exception.TeachingScheduleException.badRequest("ATTENDANCE_RANGE_TOO_LARGE",
                    "Too many attendance rows; request a shorter date range.");
        }
        return new AttendanceWorkspaceResponse(tenantId, classId, subjectId, from.toString(), to.toString(), records);
    }

    @Transactional(readOnly = true)
    public GradebookWorkspaceResponse gradebookWorkspace(String tenantId, String classId, String subjectId) {
        required(classId, "classId", 36);
        required(subjectId, "subjectId", 100);
        List<GradebookColumnResponse> columns = jdbc.query("""
                select id, label, max_score, kind, position, version, updated_at
                from lms_gradebook_columns where tenant_id = ? and class_id = ? and subject_id = ?
                order by position, id
                """, (rs, row) -> new GradebookColumnResponse(
                rs.getString("id"), rs.getString("label"), rs.getBigDecimal("max_score"),
                rs.getString("kind"), rs.getInt("position"), rs.getInt("version"),
                rs.getObject("updated_at", OffsetDateTime.class)
        ), tenantId, classId, subjectId);
        List<GradebookScoreResponse> scores = jdbc.query("""
                select student_id, column_id, score, max_score, version, updated_at
                from lms_gradebook_scores where tenant_id = ? and class_id = ? and subject_id = ?
                order by student_id, column_id
                """, (rs, row) -> new GradebookScoreResponse(
                rs.getString("student_id"), rs.getString("column_id"), rs.getBigDecimal("score"),
                rs.getBigDecimal("max_score"), rs.getInt("version"), rs.getObject("updated_at", OffsetDateTime.class)
        ), tenantId, classId, subjectId);
        List<GradebookStudentNoteResponse> notes = jdbc.query("select " + NOTE_COLUMNS + """
                 from lms_gradebook_student_notes where tenant_id = ? and class_id = ? and subject_id = ?
                order by student_id
                """, (rs, row) -> note(rs), tenantId, classId, subjectId);
        return new GradebookWorkspaceResponse(tenantId, classId, subjectId, columns, scores, notes);
    }

    private static final String NOTE_COLUMNS = "student_id, classification, classification_comment, bonus_score, version, updated_at";
    private static final java.util.Set<String> CLASSIFICATIONS = java.util.Set.of("A", "B", "C", "D", "E");

    @Override
    @Transactional
    public GradebookStudentNoteResponse upsertGradebookStudentNote(String tenantId, String actorUserId, String classId,
                                                                   String subjectId, String studentId, String classification,
                                                                   String classificationComment, BigDecimal bonusScore) {
        String grade = classification == null || classification.isBlank() ? null : classification.trim().toUpperCase();
        if (grade != null && !CLASSIFICATIONS.contains(grade)) throw new BadRequestException("classification must be A..E.");
        String comment = classificationComment == null ? null : classificationComment.trim();
        if (comment != null && comment.isEmpty()) comment = null;
        if (grade != null && comment == null) throw new BadRequestException("classificationComment is required with a classification.");
        if (comment != null && comment.length() > MAX_REMARK) throw new BadRequestException("classificationComment exceeds " + MAX_REMARK + " characters.");
        if (bonusScore != null && bonusScore.abs().compareTo(BigDecimal.TEN) > 0) throw new BadRequestException("bonusScore must be within -10..10.");
        OffsetDateTime now = serverTime();
        return jdbc.queryForObject("""
                insert into lms_gradebook_student_notes (tenant_id, class_id, subject_id, student_id, classification,
                    classification_comment, bonus_score, version, updated_by, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                on conflict (tenant_id, class_id, subject_id, student_id) do update
                  set classification = excluded.classification, classification_comment = excluded.classification_comment,
                      bonus_score = excluded.bonus_score, version = lms_gradebook_student_notes.version + 1,
                      updated_by = excluded.updated_by, updated_at = excluded.updated_at
                returning\s""" + NOTE_COLUMNS,
                (rs, row) -> note(rs), tenantId, required(classId, "classId", 36), required(subjectId, "subjectId", 100),
                required(studentId, "studentId", 36), grade, comment, bonusScore, actorUserId, now, now);
    }

    private static GradebookStudentNoteResponse note(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new GradebookStudentNoteResponse(rs.getString("student_id"), rs.getString("classification"),
                rs.getString("classification_comment"), rs.getBigDecimal("bonus_score"), rs.getInt("version"),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    @Override
    @Transactional(readOnly = true)
    public String schoolOfClass(String tenantId, String classId) {
        return jdbc.query("select school_id from academic_classes where tenant_id = ? and id = ?",
                (rs, row) -> rs.getString(1), tenantId, classId).stream().findFirst().orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public void assertStudentInClass(String tenantId, String classId, String studentId) {
        Boolean member = jdbc.queryForObject("""
                select exists (select 1 from lms_students s
                  where s.tenant_id = ? and s.id = ? and not s.preview
                    and (s.academic_class_id = ?
                         or exists (select 1 from lms_student_enrollments e
                                    where e.tenant_id = s.tenant_id and e.student_id = s.id
                                      and e.class_id = ? and upper(e.status) = 'ENROLLED')))
                """, Boolean.class, tenantId, studentId, classId, classId);
        if (!Boolean.TRUE.equals(member)) {
            throw new ForbiddenException("Student does not belong to this class.");
        }
    }

    @Transactional
    public AttendanceRecordResponse upsertAttendance(AttendanceCommand command) {
        String status = required(command.status(), "status", 16).toUpperCase();
        if (!ATTENDANCE_STATUSES.contains(status)) throw new BadRequestException("Unsupported attendance status.");
        LocalDate attendanceDate = date(command.attendanceDate(), "attendanceDate");
        if (command.lessonIndex() < 1 || command.lessonIndex() > 20) throw new BadRequestException("lessonIndex must be between 1 and 20.");
        assertClassLogOpen(command, attendanceDate);
        String entityId = required(command.classId(), "classId", 36) + ":" + required(command.studentId(), "studentId", 36)
                + ":" + required(command.subjectId(), "subjectId", 100) + ":" + attendanceDate + ":" + command.lessonIndex();
        LmsSyncOperationService.Receipt receipt = reserve(command.tenantId(), command.actorUserId(), command.operationId(),
                command.idempotencyKey(), "lms.attendance", entityId, command,
                command.expectedVersion() == null ? null : command.expectedVersion().longValue());
        if (receipt != null && receipt.replayed()) {
            return sync.result(receipt, AttendanceRecordResponse.class);
        }
        List<AttendanceRecordResponse> existing = attendanceByNaturalKey(command, attendanceDate);
        OffsetDateTime now = serverTime();
        try {
            if (existing.isEmpty()) {
                if (command.expectedVersion() != null && command.expectedVersion() != 0) throw stale(
                        command, "lms.attendance", entityId, 0L);
                jdbc.update("""
                    insert into lms_attendance_records
                      (id, tenant_id, class_id, student_id, subject_id, attendance_date, lesson_index,
                       status, version, updated_by, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                        """, IdGenerator.newId(), command.tenantId(), command.classId(), command.studentId(),
                        command.subjectId(), attendanceDate, command.lessonIndex(), status, command.actorUserId(), now, now);
            } else {
                AttendanceRecordResponse current = existing.getFirst();
                if (command.expectedVersion() != null && command.expectedVersion() != current.version()) throw stale(
                        command, "lms.attendance", entityId, (long) current.version());
                jdbc.update("""
                    update lms_attendance_records set status = ?, version = version + 1, updated_by = ?, updated_at = ?
                    where tenant_id = ? and id = ?
                        """, status, command.actorUserId(), now, command.tenantId(), current.id());
            }
            AttendanceRecordResponse result = attendanceByNaturalKey(command, attendanceDate).getFirst();
            complete(receipt, result, result.version());
            evictAttendance(command.tenantId(), command.classId());
            return result;
        } catch (RuntimeException exception) {
            abandon(receipt);
            throw exception;
        }
    }

    /** The absentees are part of the class log, so a week Phòng đào tạo confirmed (V258) refuses new marks too. */
    private void assertClassLogOpen(AttendanceCommand command, LocalDate day) {
        Boolean locked = jdbc.queryForObject("""
                select exists (
                  select 1 from lms_lesson_log_entries e
                  join teaching_schedule_events ev on ev.id = e.event_id
                  join lateral (select w.action from lms_lesson_log_week_events w
                                where w.tenant_id = e.tenant_id and w.teacher_user_id = e.teacher_user_id
                                  and w.school_id = ev.school_id and w.week_start = cast(date_trunc('week', e.lesson_date) as date)
                                order by w.seq desc limit 1) newest on newest.action <> 'REOPENED'
                  where e.tenant_id = ? and e.class_id = ? and e.lesson_date = ? and e.period_no = ?)
                """, Boolean.class, command.tenantId(), command.classId(), day, command.lessonIndex());
        if (Boolean.TRUE.equals(locked)) throw LessonLogException.weekLocked();
    }

    @Override
    @Transactional(readOnly = true)
    public void assertStudentsInClass(String tenantId, String classId, Collection<String> studentIds) {
        batch.assertStudentsInClass(tenantId, classId, studentIds);
    }

    @Override
    @Transactional
    public List<AttendanceRecordResponse> upsertAttendanceBatch(String tenantId, String actorUserId, String classId, String subjectId,
                                                                String attendanceDate, int lessonIndex, List<AttendanceMark> marks) {
        if (lessonIndex < 1 || lessonIndex > 20) throw new BadRequestException("lessonIndex must be between 1 and 20.");
        List<AttendanceRecordResponse> saved = batch.upsert(tenantId, actorUserId, required(classId, "classId", 36),
                required(subjectId, "subjectId", 100), date(attendanceDate, "attendanceDate"), lessonIndex, marks, serverTime());
        if (!saved.isEmpty()) evictAttendance(tenantId, classId);
        return saved;
    }

    private void evictAttendance(String tenantId, String classId) {
        if (caches != null) caches.evictScopesAfterCommit(tenantId, Map.of("lmsAttendanceWorkspace", List.of(classId)));
    }

    @Transactional
    public GradebookScoreResponse upsertGradebookScore(GradebookScoreCommand command) {
        String kind = required(command.kind(), "kind", 16).toUpperCase();
        if (!GRADE_KINDS.contains(kind)) throw new BadRequestException("Unsupported gradebook column kind.");
        if (command.score() == null || command.maxScore() == null || command.maxScore().signum() <= 0
                || command.score().signum() < 0 || command.score().compareTo(command.maxScore()) > 0) {
            throw new BadRequestException("Score must be between zero and maxScore.");
        }
        String entityId = required(command.classId(), "classId", 36) + ":" + required(command.studentId(), "studentId", 36)
                + ":" + required(command.subjectId(), "subjectId", 100) + ":" + required(command.columnId(), "columnId", 100);
        LmsSyncOperationService.Receipt receipt = reserve(command.tenantId(), command.actorUserId(), command.operationId(),
                command.idempotencyKey(), "lms.gradebook", entityId, command,
                command.expectedVersion() == null ? null : command.expectedVersion().longValue());
        if (receipt != null && receipt.replayed()) {
            return sync.result(receipt, GradebookScoreResponse.class);
        }
        OffsetDateTime now = serverTime();
        try {
            jdbc.update("""
                insert into lms_gradebook_columns
                  (tenant_id, class_id, subject_id, id, label, max_score, kind, position, version, updated_by, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                on conflict (tenant_id, class_id, subject_id, id) do update
                  set label = excluded.label, max_score = excluded.max_score, kind = excluded.kind,
                      position = excluded.position, version = lms_gradebook_columns.version + 1,
                      updated_by = excluded.updated_by, updated_at = excluded.updated_at
                """, command.tenantId(), command.classId(), command.subjectId(), command.columnId(),
                required(command.label(), "label", 160), command.maxScore(), kind, Math.max(0, command.position()),
                    command.actorUserId(), now, now);
            List<GradebookScoreResponse> existing = gradeByNaturalKey(command);
            if (existing.isEmpty()) {
                if (command.expectedVersion() != null && command.expectedVersion() != 0) throw stale(
                        command, "lms.gradebook", entityId, 0L);
                jdbc.update("""
                    insert into lms_gradebook_scores
                      (tenant_id, class_id, subject_id, student_id, column_id, score, max_score,
                       version, updated_by, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                        """, command.tenantId(), command.classId(), command.subjectId(), command.studentId(),
                        command.columnId(), command.score(), command.maxScore(), command.actorUserId(), now, now);
            } else {
                GradebookScoreResponse current = existing.getFirst();
                if (command.expectedVersion() != null && command.expectedVersion() != current.version()) throw stale(
                        command, "lms.gradebook", entityId, (long) current.version());
                jdbc.update("""
                    update lms_gradebook_scores set score = ?, max_score = ?, version = version + 1,
                      updated_by = ?, updated_at = ?
                    where tenant_id = ? and class_id = ? and subject_id = ? and student_id = ? and column_id = ?
                        """, command.score(), command.maxScore(), command.actorUserId(), now, command.tenantId(),
                        command.classId(), command.subjectId(), command.studentId(), command.columnId());
            }
            GradebookScoreResponse result = gradeByNaturalKey(command).getFirst();
            complete(receipt, result, result.version());
            return result;
        } catch (RuntimeException exception) {
            abandon(receipt);
            throw exception;
        }
    }

    @Override
    @Transactional
    public boolean deleteGradebookScore(String tenantId, String classId, String subjectId, String studentId, String columnId) {
        return jdbc.update("""
                delete from lms_gradebook_scores
                where tenant_id = ? and class_id = ? and subject_id = ? and student_id = ? and column_id = ?
                """, tenantId, required(classId, "classId", 36), required(subjectId, "subjectId", 100),
                required(studentId, "studentId", 36), required(columnId, "columnId", 100)) > 0;
    }

    private static final int MAX_REMARK = 500;
    private static final String REMARK_COLUMNS = "student_id, remark, version, updated_at";

    @Override
    @Transactional(readOnly = true)
    public List<StudentRemarkResponse> classRemarks(String tenantId, String classId) {
        return jdbc.query("select " + REMARK_COLUMNS + " from lms_student_remarks where tenant_id = ? and class_id = ?",
                (rs, row) -> remark(rs), tenantId, required(classId, "classId", 36));
    }

    @Override
    @Transactional
    public StudentRemarkResponse upsertStudentRemark(String tenantId, String actorUserId, String classId, String studentId,
                                                     String remark, Integer expectedVersion) {
        String text = remark == null ? "" : remark.trim();
        if (text.length() > MAX_REMARK) throw new BadRequestException("remark exceeds " + MAX_REMARK + " characters.");
        String classKey = required(classId, "classId", 36);
        String studentKey = required(studentId, "studentId", 36);
        Long expected = expectedVersion == null ? null : expectedVersion.longValue();
        OffsetDateTime now = serverTime();
        // The version check rides on the upsert: a stale write updates nothing and returns no row.
        List<StudentRemarkResponse> saved = jdbc.query("""
                insert into lms_student_remarks (tenant_id, class_id, student_id, remark, version, updated_by, created_at, updated_at)
                select ?, ?, ?, ?, 1, ?, ?, ?
                where cast(? as bigint) is null or cast(? as bigint) = 0
                   or not exists (select 1 from lms_student_remarks
                                  where tenant_id = ? and class_id = ? and student_id = ?)
                on conflict (tenant_id, class_id, student_id) do update
                  set remark = excluded.remark, version = lms_student_remarks.version + 1,
                      updated_by = excluded.updated_by, updated_at = excluded.updated_at
                  where cast(? as bigint) is null or lms_student_remarks.version = cast(? as bigint)
                returning\s""" + REMARK_COLUMNS,
                (rs, row) -> remark(rs), tenantId, classKey, studentKey, text, actorUserId, now, now,
                expected, expected, tenantId, classKey, studentKey, expected, expected);
        if (saved.isEmpty()) {
            long actual = jdbc.query("select version from lms_student_remarks where tenant_id = ? and class_id = ? and student_id = ?",
                    (rs, row) -> rs.getLong(1), tenantId, classKey, studentKey).stream().findFirst().orElse(0L);
            throw new SyncConflictException(new ConflictPayload("STALE_WRITE", null, null, "lms.studentRemark",
                    classKey + ":" + studentKey, expected, actual, serverTime(), true), "Remark has been updated by another request.");
        }
        return saved.getFirst();
    }

    private static StudentRemarkResponse remark(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new StudentRemarkResponse(rs.getString("student_id"), rs.getString("remark"), rs.getInt("version"),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    private List<AttendanceRecordResponse> attendanceByNaturalKey(AttendanceCommand command, LocalDate date) {
        return jdbc.query("""
                select id, student_id, subject_id, attendance_date, lesson_index, status, version, updated_at
                from lms_attendance_records where tenant_id = ? and class_id = ? and student_id = ?
                  and subject_id = ? and attendance_date = ? and lesson_index = ?
                """, (rs, row) -> new AttendanceRecordResponse(
                rs.getString("id"), rs.getString("student_id"), rs.getString("subject_id"),
                rs.getObject("attendance_date", LocalDate.class).toString(), rs.getInt("lesson_index"),
                rs.getString("status"), rs.getInt("version"), rs.getObject("updated_at", OffsetDateTime.class)
        ), command.tenantId(), required(command.classId(), "classId", 36), required(command.studentId(), "studentId", 36),
                required(command.subjectId(), "subjectId", 100), date, command.lessonIndex());
    }

    private List<GradebookScoreResponse> gradeByNaturalKey(GradebookScoreCommand command) {
        return jdbc.query("""
                select student_id, column_id, score, max_score, version, updated_at from lms_gradebook_scores
                where tenant_id = ? and class_id = ? and subject_id = ? and student_id = ? and column_id = ?
                """, (rs, row) -> new GradebookScoreResponse(
                rs.getString("student_id"), rs.getString("column_id"), rs.getBigDecimal("score"),
                rs.getBigDecimal("max_score"), rs.getInt("version"), rs.getObject("updated_at", OffsetDateTime.class)
        ), command.tenantId(), required(command.classId(), "classId", 36), required(command.subjectId(), "subjectId", 100),
                required(command.studentId(), "studentId", 36), required(command.columnId(), "columnId", 100));
    }

    private LocalDate date(String value, String field) {
        try { return LocalDate.parse(required(value, field, 10)); }
        catch (java.time.format.DateTimeParseException exception) { throw new BadRequestException(field + " must use yyyy-MM-dd."); }
    }

    private String required(String value, String field, int max) {
        if (value == null || value.isBlank()) throw new BadRequestException(field + " is required.");
        String normalized = value.trim();
        if (normalized.length() > max) throw new BadRequestException(field + " exceeds " + max + " characters.");
        return normalized;
    }

    private SyncConflictException stale(AttendanceCommand command, String entityType, String entityId, long actual) {
        return new SyncConflictException(new ConflictPayload("STALE_WRITE", command.operationId(), command.idempotencyKey(),
                entityType, entityId, command.expectedVersion() == null ? null : command.expectedVersion().longValue(),
                actual, serverTime(), true), "Academic record has been updated by another request.");
    }

    private SyncConflictException stale(GradebookScoreCommand command, String entityType, String entityId, long actual) {
        return new SyncConflictException(new ConflictPayload("STALE_WRITE", command.operationId(), command.idempotencyKey(),
                entityType, entityId, command.expectedVersion() == null ? null : command.expectedVersion().longValue(),
                actual, serverTime(), true), "Academic record has been updated by another request.");
    }

    private LmsSyncOperationService.Receipt reserve(String tenant, String account, String operationId, String key,
                                                     String entityType, String entityId, Object payload, Long expected) {
        return sync == null ? null : sync.reserve(tenant, account, operationId, key, entityType, entityId, payload, expected).orElse(null);
    }

    private void complete(LmsSyncOperationService.Receipt receipt, Object result, long version) {
        if (receipt != null) sync.complete(receipt, result, version);
    }

    private void abandon(LmsSyncOperationService.Receipt receipt) {
        if (receipt != null) sync.abandon(receipt);
    }

    private OffsetDateTime serverTime() { return sync == null ? OffsetDateTime.now() : sync.serverTime(); }

}
