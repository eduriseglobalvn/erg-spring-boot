package com.erg.ergspringboot.lms.internal.practice;

import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.instant;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.iso;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.parseInstant;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.range;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.text;
import static com.erg.ergspringboot.lms.internal.practice.PracticeStore.timestamp;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.CreatePracticeAssignmentsRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeAssignment;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeAttempt;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeProgress;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeRetakeGrant;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeStudentProgress;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.PracticeTaskResult;
import com.erg.ergspringboot.lms.internal.practice.PracticeDtos.UpdatePracticeAssignmentRequest;
import com.erg.ergspringboot.lms.internal.practice.PracticeStore.Head;
import com.erg.ergspringboot.lms.internal.practice.PracticeStore.Stats;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Teacher side of practice assignments: which exam of the ERG Practice desktop app a class got, and how the class did.
 * The exam itself and its grading live in the app; scores arrive as the app computed them.
 */
@Service
@Transactional("postgresTransactionManager")
public class PracticeAssignmentService {

    static final Set<String> APPS = Set.of("word", "excel", "powerpoint");
    static final Set<String> KINDS = Set.of("training", "testing");
    /** Leaves room for the " (n)" a re-assignment appends inside the 255-character column. */
    private static final int TITLE_MAX = 240;
    private static final int LIST_LIMIT = 200;
    private static final int ROSTER_LIMIT = 500;
    private static final Pattern NUMBERED = Pattern.compile("^(.*) \\(([0-9]{1,6})\\)$");

    /** studentCount uses the roster rule of StudentRepository.findAudienceStudentsInClasses; the counted hand-in decides "passed". */
    private static final String VIEW_SQL = """
            select a.id, a.class_id, c.name as class_name, a.exam_id, a.title, a.app, a.task_count, a.pass_score, a.kind,
                   a.open_at, a.due_at, a.closed_at, a.assigned_by, a.created_at,
                   (select count(*) from lms_students s
                     where s.tenant_id = a.tenant_id and s.academic_class_id = a.class_id and s.auth_user_id is not null
                       and (s.status is null or lower(s.status) in ('active', 'enrolled')) and s.preview = false) as student_count,
                   coalesce(p.submitted, 0) as submitted_count, coalesce(p.passed, 0) as passed_count
            from lms_practice_assignments a
            left join academic_classes c on c.tenant_id = a.tenant_id and c.id = a.class_id
            left join lateral (
                select count(*) as submitted, count(*) filter (where x.counted_passed) as passed
                from (select case when a.kind = 'training'
                                  then (array_agg(t.passed order by t.score desc, t.created_at desc, t.id desc))[1]
                                  else (array_agg(t.passed order by t.created_at desc, t.id desc))[1] end as counted_passed
                      from lms_practice_attempts t
                      where t.tenant_id = a.tenant_id and t.assignment_id = a.id
                      group by t.student_id) x
            ) p on true
            where a.tenant_id = ? and a.deleted_at is null and
            """;

    private final JdbcTemplate jdbc;
    private final PracticeStore store;
    private final LmsAssignmentAccessPolicy policy;
    private final StudentRepository students;
    private final ObjectMapper mapper;

    public PracticeAssignmentService(JdbcTemplate jdbc, PracticeStore store, LmsAssignmentAccessPolicy policy,
                                     StudentRepository students, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.store = store;
        this.policy = policy;
        this.students = students;
        this.mapper = mapper;
    }

    /** One assignment per class. Not idempotent: sending it twice gives the class the exam twice, as "(2)". */
    public List<PracticeAssignment> create(UserAccessContext access, CreatePracticeAssignmentsRequest body) {
        if (body == null) throw new BadRequestException("body is required");
        List<String> classIds = body.classIds() == null ? List.of() : body.classIds().stream()
                .filter(Objects::nonNull).map(String::trim).filter(id -> !id.isEmpty()).distinct().toList();
        if (classIds.isEmpty() || classIds.size() > 50) throw new BadRequestException("classIds must name 1 to 50 classes");
        String examId = text(body.examId(), "examId", 128);
        String examTitle = text(body.examTitle(), "examTitle", TITLE_MAX);
        String app = oneOf(body.app(), APPS, "app");
        String kind = oneOf(body.kind(), KINDS, "kind");
        int taskCount = range(body.taskCount(), 1, PracticeAttemptService.MAX_TASKS, "taskCount");
        int passScore = range(body.passScore(), 0, PracticeAttemptService.MAX_SCORE, "passScore");
        String base = body.title() == null || body.title().isBlank() ? examTitle : text(body.title(), "title", TITLE_MAX);
        Instant openAt = parseInstant(body.openAt(), "openAt");
        Instant dueAt = parseInstant(body.dueAt(), "dueAt");
        if (openAt != null && dueAt != null && !dueAt.isAfter(openAt)) throw new BadRequestException("dueAt must be after openAt");
        String tenantId = access.tenantId();
        classIds.forEach(classId -> policy.ensureClassScope(tenantId, classId, access));

        Instant now = Instant.now();
        List<String> ids = new ArrayList<>();
        for (String classId : classIds) {
            String id = IdGenerator.newId();
            jdbc.update("""
                    insert into lms_practice_assignments (tenant_id, id, class_id, exam_id, title, app, task_count, pass_score, kind,
                        open_at, due_at, assigned_by, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, tenantId, id, classId, examId, numbered(tenantId, classId, base), app, taskCount, passScore, kind,
                    timestamp(openAt), timestamp(dueAt), access.userId(), timestamp(now), timestamp(now));
            ids.add(id);
        }
        return views(tenantId, "a.id = any(?)", (Object) ids.toArray(String[]::new));
    }

    /** With {@code classId}: that class. Without: every class in the caller's scope plus what the caller assigned. Newest first. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<PracticeAssignment> list(UserAccessContext access, String classId) {
        String tenantId = access.tenantId();
        if (classId != null && !classId.isBlank()) {
            policy.ensureClassScope(tenantId, classId.trim(), access);
            return views(tenantId, "a.class_id = ?", classId.trim());
        }
        // Same scope rule as LmsAssignmentAccessPolicy.ensureClassScope, as one SQL filter.
        if (!access.managedClassIds().contains("*")) {
            return views(tenantId, "(a.assigned_by = ? or a.class_id = any(?))", access.userId(),
                    access.managedClassIds().toArray(String[]::new));
        }
        if (access.managedEducationUnitIds().contains("*")) return views(tenantId, "true");
        return views(tenantId, "(a.assigned_by = ? or c.school_id = any(?))", access.userId(),
                access.managedEducationUnitIds().toArray(String[]::new));
    }

    /**
     * One row per student on the class roster. countedScore: best score for training; for testing the newest hand-in, so after a
     * granted retake the new result counts even when it is lower (house rule).
     * shortcut: a student who handed in and then left the class is not listed, add them when teachers ask for it.
     */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public PracticeProgress progress(UserAccessContext access, String id) {
        Head head = managed(access, id);
        String tenantId = access.tenantId();
        Map<String, Stats> stats = store.stats(tenantId, id, null);
        List<PracticeStudentProgress> rows = students
                .findAudienceStudentsInClasses(tenantId, List.of(head.classId()), PageRequest.of(0, ROSTER_LIMIT)).stream()
                .map(student -> {
                    Stats s = stats.get(student.getId());
                    if (s == null) {
                        return new PracticeStudentProgress(student.getId(), student.getFullName(), 0, null, null, null, null, null, null, false);
                    }
                    boolean best = !head.testing();
                    return new PracticeStudentProgress(student.getId(), student.getFullName(), s.count(), s.best(), s.latest(),
                            best ? s.best() : s.latest(), best ? s.bestPassed() : s.latestPassed(), iso(s.lastAt()),
                            best ? s.bestLate() : s.latestLate(), head.testing() && s.retakeGranted());
                }).toList();
        return new PracticeProgress(views(tenantId, "a.id = ?", id).getFirst(), rows);
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<PracticeAttempt> attempts(UserAccessContext access, String id, String studentId) {
        managed(access, id);
        return jdbc.query("""
                select id, client_attempt_id, started_at, finished_at, created_at, duration_seconds, score, passed, correct_count,
                       task_count, late, tasks, file_size
                from lms_practice_attempts where tenant_id = ? and assignment_id = ? and student_id = ?
                order by created_at desc, id desc
                """, (rs, i) -> new PracticeAttempt(rs.getString("id"), rs.getString("client_attempt_id"),
                iso(instant(rs.getTimestamp("started_at"))), iso(instant(rs.getTimestamp("finished_at"))),
                iso(instant(rs.getTimestamp("created_at"))), rs.getInt("duration_seconds"), rs.getInt("score"),
                rs.getBoolean("passed"), rs.getInt("correct_count"), rs.getInt("task_count"), rs.getBoolean("late"),
                mapper.readValue(rs.getString("tasks"), new TypeReference<List<PracticeTaskResult>>() { }),
                rs.getObject("file_size", Long.class)), access.tenantId(), id, studentId);
    }

    /** One more hand-in on a testing assignment, only once the student has used what they had. */
    public PracticeRetakeGrant retake(UserAccessContext access, String id, String studentId) {
        Head head = managed(access, id);
        if (!head.testing()) throw new BadRequestException("only a testing assignment limits hand-ins");
        String tenantId = access.tenantId();
        store.lock(tenantId, id, studentId);
        Stats stats = store.stats(tenantId, id, studentId).get(studentId);
        if (stats == null || stats.count() < 1 + stats.grants()) {
            throw new ConflictException("the student still has a hand-in left on this assignment");
        }
        jdbc.update("insert into lms_practice_retake_grants (tenant_id, id, assignment_id, student_id, granted_by, granted_at) "
                + "values (?, ?, ?, ?, ?, ?)", tenantId, IdGenerator.newId(), id, studentId, access.userId(), timestamp(Instant.now()));
        return new PracticeRetakeGrant(studentId, true);
    }

    public PracticeAssignment update(UserAccessContext access, String id, UpdatePracticeAssignmentRequest body) {
        Head head = managed(access, id);
        if (body == null) throw new BadRequestException("body is required");
        Instant now = Instant.now();
        String title = body.title() == null ? head.title() : text(body.title(), "title", 255);
        Instant dueAt = body.dueAt() == null ? head.dueAt() : parseInstant(body.dueAt(), "dueAt");
        Instant closedAt = body.closed() == null ? head.closedAt() : !body.closed() ? null : head.closedAt() == null ? now : head.closedAt();
        jdbc.update("update lms_practice_assignments set title = ?, due_at = ?, closed_at = ?, updated_at = ? where tenant_id = ? and id = ?",
                title, timestamp(dueAt), timestamp(closedAt), timestamp(now), access.tenantId(), id);
        return views(access.tenantId(), "a.id = ?", id).getFirst();
    }

    /** Hides the assignment from teachers and students; the results already sent stay in the table. */
    public void delete(UserAccessContext access, String id) {
        managed(access, id);
        Instant now = Instant.now();
        jdbc.update("update lms_practice_assignments set deleted_at = ?, updated_at = ? where tenant_id = ? and id = ?",
                timestamp(now), timestamp(now), access.tenantId(), id);
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public void requireManaged(UserAccessContext access, String id) {
        managed(access, id);
    }

    /** The assignment, when the caller assigned it or manages its class. */
    private Head managed(UserAccessContext access, String id) {
        Head head = store.head(access.tenantId(), id);
        if (!head.assignedBy().equals(access.userId())) policy.ensureClassScope(access.tenantId(), head.classId(), access);
        return head;
    }

    private List<PracticeAssignment> views(String tenantId, String filter, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = tenantId;
        System.arraycopy(args, 0, all, 1, args.length);
        return jdbc.query(VIEW_SQL + filter + " order by a.created_at desc, a.id desc limit " + LIST_LIMIT,
                (rs, i) -> new PracticeAssignment(rs.getString("id"), rs.getString("class_id"), rs.getString("class_name"),
                        rs.getString("exam_id"), rs.getString("title"), rs.getString("app"), rs.getInt("task_count"),
                        rs.getInt("pass_score"), rs.getString("kind"), iso(instant(rs.getTimestamp("open_at"))),
                        iso(instant(rs.getTimestamp("due_at"))), rs.getTimestamp("closed_at") != null, rs.getString("assigned_by"),
                        iso(instant(rs.getTimestamp("created_at"))), rs.getInt("student_count"), rs.getInt("submitted_count"),
                        rs.getInt("passed_count")), all);
    }

    /**
     * The rule of quiz assignments (AssignmentReassignNaming), which goes by the name: the plain name the first time, then
     * "(2)", "(3)"... after the highest number the class already has for it. Earlier ones are never renamed. Locked per class,
     * so two creates at once never take the same number.
     */
    private String numbered(String tenantId, String classId, String base) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "lms-practice-name:" + tenantId + ":" + classId);
        int[] last = {0};
        jdbc.query("""
                select title from lms_practice_assignments
                where tenant_id = ? and class_id = ? and deleted_at is null and (title = ? or title like ? escape '\\')
                """, rs -> {
            last[0] = Math.max(last[0], numberOf(rs.getString("title"), base));
        }, tenantId, classId, base, PracticeStore.escapeLike(base) + " (%)");
        return last[0] == 0 ? base : base + " (" + (last[0] + 1) + ")";
    }

    /** 1 for the plain name, n for "&lt;base&gt; (n)", 0 for anything else. */
    static int numberOf(String title, String base) {
        if (title.equals(base)) return 1;
        Matcher m = NUMBERED.matcher(title);
        return m.matches() && m.group(1).equals(base) ? Integer.parseInt(m.group(2)) : 0;
    }

    private static String oneOf(String value, Set<String> allowed, String field) {
        if (value == null || !allowed.contains(value)) {
            throw new BadRequestException(field + " must be one of " + allowed.stream().sorted().toList());
        }
        return value;
    }
}
