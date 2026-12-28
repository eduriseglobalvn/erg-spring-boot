package com.erg.ergspringboot.lms.internal.practice;

import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.MEMBER_SQL;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.instant;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.iso;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.parseInstant;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.range;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.text;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.timestamp;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.MyPracticeAssignment;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.SubmitPracticeAttemptRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.SubmitPracticeAttemptResponse;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeTaskResult;
import com.erg.ergspringboot.lms.internal.practice.PracticeStore.Head;
import com.erg.ergspringboot.lms.internal.practice.PracticeStore.Stats;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Student side of practice assignments: what the student's classes were given, and the results the desktop app sends back.
 * The app grades on the student's PC, so a score cannot be checked here and is stored as sent. Nothing is written to the
 * quiz tables and no XP, pet or rank is awarded.
 */
@Service
@Transactional("postgresTransactionManager")
public class PracticeAttemptService {

    static final int MAX_SCORE = 1000;
    static final int MAX_TASKS = 200;
    private static final int MAX_TEXT = 2000;
    private static final int LIST_LIMIT = 200;

    private final JdbcTemplate jdbc;
    private final PracticeStore store;
    private final LmsAssignmentAccessPolicy policy;
    private final ObjectMapper mapper;

    public PracticeAttemptService(JdbcTemplate jdbc, PracticeStore store, LmsAssignmentAccessPolicy policy, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.store = store;
        this.policy = policy;
        this.mapper = mapper;
    }

    /** Assignments of the student's classes that have opened, newest first; an account that is not a student has none. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<MyPracticeAssignment> mine(UserAccessContext access) {
        Optional<Student> learner = policy.learner(access.tenantId(), access.userId());
        if (learner.isEmpty()) return List.of();
        return jdbc.query("""
                select a.id, a.exam_id, a.title, a.app, a.kind, u.full_name as teacher_name, c.name as class_name,
                       a.open_at, a.due_at, a.closed_at, a.task_count, a.pass_score, t.n, t.best, t.latest,
                       k.version as package_version, k.size_bytes as package_size,
                       (select count(*) from lms_practice_retake_grants g
                         where g.tenant_id = a.tenant_id and g.assignment_id = a.id and g.student_id = s.id) as grants
                from lms_students s
                join lms_practice_assignments a on a.tenant_id = s.tenant_id and a.deleted_at is null
                     and (a.open_at is null or a.open_at <= ?) and
                """ + MEMBER_SQL + """
                left join academic_classes c on c.tenant_id = a.tenant_id and c.id = a.class_id
                left join lms_practice_packages k on k.tenant_id = a.tenant_id and k.exam_id = a.exam_id
                left join users u on u.id = a.assigned_by
                left join lateral (
                    select count(*) as n, max(x.score) as best,
                           (array_agg(x.score order by x.created_at desc, x.id desc))[1] as latest
                    from lms_practice_attempts x
                    where x.tenant_id = a.tenant_id and x.assignment_id = a.id and x.student_id = s.id) t on true
                where s.tenant_id = ? and s.id = ?
                order by a.created_at desc, a.id desc limit\s""" + LIST_LIMIT, (rs, i) -> {
            int count = rs.getInt("n");
            boolean testing = "testing".equals(rs.getString("kind"));
            return new MyPracticeAssignment(rs.getString("id"), rs.getString("exam_id"), rs.getString("title"), rs.getString("app"),
                    rs.getString("kind"), rs.getString("teacher_name"), rs.getString("class_name"),
                    iso(instant(rs.getTimestamp("open_at"))), iso(instant(rs.getTimestamp("due_at"))),
                    rs.getTimestamp("closed_at") != null, rs.getInt("task_count"), rs.getInt("pass_score"), count,
                    count == 0 ? null : rs.getInt("best"), count == 0 ? null : rs.getInt("latest"),
                    testing && rs.getInt("grants") > 0 && count < 1 + rs.getInt("grants"),
                    rs.getString("package_version"), rs.getObject("package_size", Long.class));
        }, timestamp(Instant.now()), access.tenantId(), learner.get().getId());
    }

    /**
     * Stores one hand-in. The same {@code clientAttemptId} again answers with the stored one, so the app may retry freely.
     * A testing assignment takes one hand-in plus one per retake a teacher granted; the per-student lock makes two posts
     * at once queue instead of both passing. After {@code dueAt} the hand-in is kept and marked late (by arrival time: the
     * clock of the student's PC is not trusted).
     */
    public SubmitPracticeAttemptResponse submit(UserAccessContext access, String id, SubmitPracticeAttemptRequest body) {
        String tenantId = access.tenantId();
        Student learner = learner(access);
        Instant now = Instant.now();
        Head head = opened(tenantId, id, learner, now);
        if (body == null) throw new BadRequestException("body is required");
        String clientAttemptId = text(body.clientAttemptId(), "clientAttemptId", 64);
        Instant startedAt = required(body.startedAt(), "startedAt");
        Instant finishedAt = required(body.finishedAt(), "finishedAt");
        if (finishedAt.isBefore(startedAt)) throw new BadRequestException("finishedAt must not be before startedAt");
        int duration = range(body.durationSeconds(), 0, 864_000, "durationSeconds");
        int score = range(body.score(), 0, MAX_SCORE, "score");
        int taskCount = range(body.taskCount(), 0, MAX_TASKS, "taskCount");
        int correctCount = range(body.correctCount(), 0, taskCount, "correctCount");
        if (body.passed() == null) throw new BadRequestException("passed is required");
        List<PracticeTaskResult> tasks = tasks(body.tasks(), taskCount, correctCount);

        store.lock(tenantId, id, learner.getId());
        List<SubmitPracticeAttemptResponse> stored = jdbc.query("""
                select id, late from lms_practice_attempts
                where tenant_id = ? and assignment_id = ? and student_id = ? and client_attempt_id = ?
                """, (rs, i) -> response(tenantId, id, learner.getId(), rs.getString("id"), rs.getBoolean("late")),
                tenantId, id, learner.getId(), clientAttemptId);
        if (!stored.isEmpty()) return stored.getFirst();

        if (head.closedAt() != null) throw new ConflictException("The practice assignment is closed");
        requireHandInLeft(tenantId, head, learner);
        boolean late = head.dueAt() != null && now.isAfter(head.dueAt());
        String attemptId = IdGenerator.newId();
        jdbc.update("""
                insert into lms_practice_attempts (tenant_id, id, assignment_id, student_id, client_attempt_id, started_at,
                    finished_at, duration_seconds, score, passed, correct_count, task_count, late, tasks, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), ?)
                """, tenantId, attemptId, id, learner.getId(), clientAttemptId, timestamp(startedAt), timestamp(finishedAt),
                duration, score, body.passed(), correctCount, taskCount, late, mapper.writeValueAsString(tasks), timestamp(now));
        return response(tenantId, id, learner.getId(), attemptId, late);
    }

    /** The exam of an assignment the caller may start now: a test is not shown before it opens, after it closed or once it is handed in. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public String startable(UserAccessContext access, String id) {
        Student learner = learner(access);
        Head head = opened(access.tenantId(), id, learner, Instant.now());
        if (head.closedAt() != null) throw new ConflictException("The practice assignment is closed");
        requireHandInLeft(access.tenantId(), head, learner);
        return head.examId();
    }

    /** The id of the caller's own hand-in. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public String own(UserAccessContext access, String id, String clientAttemptId) {
        List<String> rows = jdbc.queryForList("""
                select id from lms_practice_attempts where tenant_id = ? and assignment_id = ? and student_id = ? and client_attempt_id = ?
                """, String.class, access.tenantId(), id, learner(access).getId(), clientAttemptId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("practice attempt not found");
        return rows.getFirst();
    }

    private Student learner(UserAccessContext access) {
        return policy.learner(access.tenantId(), access.userId())
                .orElseThrow(() -> new ForbiddenException("Only a student account can hand in practice results"));
    }

    private Head opened(String tenantId, String id, Student learner, Instant now) {
        Head head = store.head(tenantId, id);
        if (!member(tenantId, head, learner.getId()) || (head.openAt() != null && now.isBefore(head.openAt()))) {
            throw new ForbiddenException("This practice assignment is not open for you");
        }
        return head;
    }

    private void requireHandInLeft(String tenantId, Head head, Student learner) {
        Stats stats = store.stats(tenantId, head.id(), learner.getId()).get(learner.getId());
        if (head.testing() && stats != null && stats.count() >= 1 + stats.grants()) {
            throw new ConflictException("This test was already handed in; the teacher can grant a retake");
        }
    }

    private SubmitPracticeAttemptResponse response(String tenantId, String assignmentId, String studentId, String attemptId, boolean late) {
        Stats stats = store.stats(tenantId, assignmentId, studentId).get(studentId);
        return new SubmitPracticeAttemptResponse(attemptId, late, stats.count(), stats.best(), stats.latest());
    }

    /** Read from the database, not from the cached learner snapshot: a student moved to another class must not keep the old one. */
    private boolean member(String tenantId, Head head, String studentId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from lms_students s join lms_practice_assignments a on a.tenant_id = s.tenant_id and a.id = ?
                               where s.tenant_id = ? and s.id = ? and
                """ + MEMBER_SQL + ")", Boolean.class, head.id(), tenantId, studentId));
    }

    private static Instant required(String value, String field) {
        Instant parsed = parseInstant(value, field);
        if (parsed == null) throw new BadRequestException(field + " is required");
        return parsed;
    }

    /**
     * The per-task detail may be left out. When sent it must agree with the totals; long texts are cut instead of
     * refusing a result the student cannot produce again.
     */
    private static List<PracticeTaskResult> tasks(List<PracticeTaskResult> sent, int taskCount, int correctCount) {
        if (sent == null || sent.isEmpty()) return List.of();
        if (sent.size() > MAX_TASKS) throw new BadRequestException("tasks must have at most " + MAX_TASKS + " items");
        if (sent.contains(null)) throw new BadRequestException("tasks must not contain null");
        long correct = sent.stream().filter(task -> Boolean.TRUE.equals(task.correct())).count();
        if (sent.size() != taskCount || correct != correctCount) {
            throw new BadRequestException("tasks must match taskCount and correctCount");
        }
        return sent.stream().map(task -> new PracticeTaskResult(cut(task.taskId(), 64), index(task.projectIndex(), "projectIndex"),
                index(task.taskIndex(), "taskIndex"), cut(task.skill(), 200), cut(task.text(), MAX_TEXT),
                Boolean.TRUE.equals(task.correct()), cut(task.reason(), MAX_TEXT))).toList();
    }

    private static Integer index(Integer value, String field) {
        return value == null ? null : range(value, 0, 10_000, "tasks." + field);
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
