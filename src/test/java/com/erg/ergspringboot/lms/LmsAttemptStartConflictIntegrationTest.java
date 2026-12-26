package com.erg.ergspringboot.lms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.StartAttemptRequest;
import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.lms.internal.attempt.LmsAttemptUseCase;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentResource;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;

/**
 * SRV-09: the 409s on POST /api/v1/lms/attempts. Starts run in their own committed transactions, two at a
 * time, the way a double click or two open tabs reach the server. Also the live monitor's retake grant (the limit it
 * raises, its audit row, the latest hand-in counting) and reminders (recipients only, 10-minute limit).
 */
@ActiveProfiles("test")
@SpringBootTest(properties = "erg.quiz.media.signing-secret=lms-attempt-race-test-signing-secret-0123456789")
@EnabledIf("postgresAvailable")
class LmsAttemptStartConflictIntegrationTest {
    private static final String TENANT = "tenant-attempt-race";
    private static final String QUIZ = "qz_math_g6_base";
    private static final int ROUNDS = 10;

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    static boolean postgresAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private EntityManager entityManager;
    @Autowired private LmsAttemptUseCase attempts;
    @Autowired private AttemptRepository attemptRepository;
    @Autowired private LmsLiveProgressActions actions;
    @Autowired private JdbcTemplate jdbc;
    private TransactionTemplate tx;

    @Autowired
    void transactions(@Qualifier("postgresTransactionManager") PlatformTransactionManager manager) {
        tx = new TransactionTemplate(manager);
    }

    @Test
    void doubleClickWithTheSameKeyReturnsOneAttemptToBoth() {
        for (int round = 0; round < ROUNDS; round++) {
            Learner learner = seed(null);
            String key = "start-" + UUID.randomUUID();
            List<Object> outcomes = race(() -> start(learner, key), () -> start(learner, key));
            assertThat(outcomes).as("round %d", round).allMatch(AttemptResponse.class::isInstance);
            assertThat(ids(outcomes)).as("round %d", round).hasSize(1);
        }
    }

    @Test
    void twoDevicesStartingTogetherShareTheOpenAttempt() {
        for (int round = 0; round < ROUNDS; round++) {
            Learner learner = seed(null);
            List<Object> outcomes = race(() -> start(learner, "start-" + UUID.randomUUID()),
                    () -> start(learner, "start-" + UUID.randomUUID()));
            assertThat(outcomes).as("round %d", round).allMatch(AttemptResponse.class::isInstance);
            assertThat(ids(outcomes)).as("round %d", round).hasSize(1);
        }
    }

    @Test
    void twoDevicesResumingTogetherBothGetTheOpenAttempt() {
        for (int round = 0; round < ROUNDS; round++) {
            Learner learner = seed(null);
            AttemptResponse open = start(learner, "start-" + UUID.randomUUID());
            List<Object> outcomes = race(() -> start(learner, "start-" + UUID.randomUUID()),
                    () -> start(learner, "start-" + UUID.randomUUID()));
            assertThat(outcomes).as("round %d", round).allMatch(AttemptResponse.class::isInstance);
            assertThat(ids(outcomes)).as("round %d", round).containsExactly(open.id());
        }
    }

    @Test
    void testingResumesTheOpenAttemptAndRefusesAStartAfterHandIn() {
        Learner learner = seed(Assignment.KIND_TESTING);
        AttemptResponse first = start(learner, "start-" + UUID.randomUUID());
        // Dropped connection: a fresh start (new key) gets the same open attempt back.
        assertThat(start(learner, "start-" + UUID.randomUUID()).id()).isEqualTo(first.id());
        handIn(learner, first.id());

        assertThatThrownBy(() -> start(learner, "start-" + UUID.randomUUID()))
                .isInstanceOf(ConflictException.class).hasMessage("attempt limit reached");
    }

    @Test
    void trainingAllowsAThirdAttemptAfterTwoHandIns() {
        Learner learner = seed(Assignment.KIND_TRAINING);
        List<String> handedIn = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            AttemptResponse attempt = start(learner, "start-" + UUID.randomUUID());
            handIn(learner, attempt.id());
            handedIn.add(attempt.id());
        }

        AttemptResponse third = start(learner, "start-" + UUID.randomUUID());

        assertThat(handedIn).doesNotHaveDuplicates();
        assertThat(third.id()).isNotIn(handedIn);
    }

    @Test
    void aGrantedRetakeOpensExactlyOneMoreAttemptIsAuditedAndTheLatestHandInCounts() {
        Learner learner = seed(Assignment.KIND_TESTING);
        String studentId = studentId(learner);
        UserAccessContext teacher = teacher(learner, "class-" + suffix(learner));
        AttemptResponse first = start(learner, "start-" + UUID.randomUUID());
        assertThatThrownBy(() -> asTeacher(teacher, () -> actions.grantRetake(learner.assignmentId(), studentId, teacher)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("in progress");
        handIn(learner, first.id(), 90d);

        // Not the author: the author keeps their assignment outside class scope (BUG-033).
        UserAccessContext stranger = new UserAccessContext("usr-stranger-" + suffix(learner), TENANT, List.of(),
                List.of("class-elsewhere"), null, null);
        assertThatThrownBy(() -> asTeacher(stranger, () -> actions.grantRetake(learner.assignmentId(), studentId, stranger)))
                .isInstanceOf(ApiException.class);
        var grant = asTeacher(teacher, () -> actions.grantRetake(learner.assignmentId(), studentId, teacher));
        assertThat(grant.grantedBy()).isEqualTo(teacher.userId());
        assertThatThrownBy(() -> asTeacher(teacher, () -> actions.grantRetake(learner.assignmentId(), studentId, teacher)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("attempt left");

        AttemptResponse retake = start(learner, "start-" + UUID.randomUUID());
        assertThat(retake.id()).isNotEqualTo(first.id());
        handIn(learner, retake.id(), 40d);
        assertThatThrownBy(() -> start(learner, "start-" + UUID.randomUUID()))
                .isInstanceOf(ConflictException.class).hasMessage("attempt limit reached");

        setDueAt(learner, OffsetDateTime.now().minusMinutes(2)); // the window is over: the score counts for the learner
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, teacher.userId(), "teacher"))) {
            tx.executeWithoutResult(status -> {
                assertThat(jdbc.queryForList("select granted_by from lms_attempt_grants where tenant_id = ? and assignment_id = ?",
                        String.class, TENANT, learner.assignmentId())).containsExactly(teacher.userId());
                // Both attempts stay; the score that counts is the retake, though it is lower.
                assertThat(attemptRepository.countByStatusInForStudentAssignmentQuiz(TENANT, learner.assignmentId(), QUIZ,
                        studentId, LmsStatePolicy.completedAttemptStates())).isEqualTo(2);
                assertThat(attemptRepository.summarizeStudentDashboardScores(TENANT, studentId, null).averagePercent())
                        .isEqualTo(40d);
                // The progress page's "best" of a test is the latest hand-in too.
                assertThat(attemptRepository.findBestAttemptScoresForRecipients(TENANT, learner.assignmentId(), List.of(studentId)))
                        .singleElement().satisfies(score -> assertThat(score.id()).isEqualTo(retake.id()));
            });
        }
    }

    @Test
    void aPastDueTestRefusesAGrantItCouldNotHonour() {
        Learner learner = seed(Assignment.KIND_TESTING);
        UserAccessContext teacher = teacher(learner, "class-" + suffix(learner));
        handIn(learner, start(learner, "start-" + UUID.randomUUID()).id(), 90d);
        setDueAt(learner, OffsetDateTime.now().minusMinutes(5));
        assertThatThrownBy(() -> asTeacher(teacher,
                () -> actions.grantRetake(learner.assignmentId(), studentId(learner), teacher)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("hết hạn");
    }

    @Test
    void theLearnersAverageWaitsForTheTestsReleaseAndLeavesOutSelfPractice() {
        Learner learner = seed(Assignment.KIND_TESTING);
        handIn(learner, start(learner, "start-" + UUID.randomUUID()).id(), 90d);
        setDueAt(learner, OffsetDateTime.now().plusHours(1));
        assertThat(average(learner)).isNull();
        setDueAt(learner, OffsetDateTime.now().minusMinutes(1)); // over, but still inside the 90 s margin
        assertThat(average(learner)).isNull();
        setDueAt(learner, OffsetDateTime.now().minusMinutes(2));
        assertThat(average(learner)).isEqualTo(90d);
        inTenant(learner, () -> jdbc.update("update lms_assignments set due_at = null, start_at = now() - interval '10 minutes', "
                + "max_duration_minutes = 45 where tenant_id = ? and id = ?", TENANT, learner.assignmentId()));
        assertThat(average(learner)).isNull();
        inTenant(learner, () -> jdbc.update("update lms_attempts set assignment_id = null where tenant_id = ? and student_id = ?",
                TENANT, studentId(learner)));
        assertThat(average(learner)).isNull();
    }

    private void setDueAt(Learner learner, OffsetDateTime dueAt) {
        inTenant(learner, () -> jdbc.update("update lms_assignments set due_at = ? where tenant_id = ? and id = ?",
                dueAt, TENANT, learner.assignmentId()));
    }

    private Double average(Learner learner) {
        return inTenant(learner, () -> attemptRepository.summarizeStudentDashboardScores(TENANT, studentId(learner), null).averagePercent());
    }

    private <T> T inTenant(Learner learner, Supplier<T> call) {
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, learner.access().userId(), "student"))) {
            return tx.execute(status -> call.get());
        }
    }

    @Test
    void aTrainingAssignmentHasNoRetakeToGrant() {
        Learner learner = seed(Assignment.KIND_TRAINING);
        UserAccessContext teacher = teacher(learner, "class-" + suffix(learner));
        assertThatThrownBy(() -> asTeacher(teacher,
                () -> actions.grantRetake(learner.assignmentId(), studentId(learner), teacher)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void remindersReachOnlyStudentsWhoHaveNotHandedInAtMostOncePerTenMinutes() {
        Learner learner = seed(Assignment.KIND_TESTING);
        String studentId = studentId(learner);
        UserAccessContext teacher = teacher(learner, "class-" + suffix(learner));

        var sent = asTeacher(teacher,
                () -> actions.remind(learner.assignmentId(), List.of(studentId, "stu-not-a-recipient"), teacher));
        assertThat(sent.results()).extracting(r -> r.status()).containsExactly("sent", "skipped");
        var again = asTeacher(teacher, () -> actions.remind(learner.assignmentId(), List.of(studentId), teacher));
        assertThat(again.results()).extracting(r -> r.status()).containsExactly("rate_limited");
        assertThat(again.results().getFirst().remindedAt()).isEqualTo(sent.results().getFirst().remindedAt());
        assertThat(asTeacher(teacher, () -> actions.reminders(learner.assignmentId(), teacher)).remindedAt())
                .containsOnlyKeys(studentId);

        handIn(learner, start(learner, "start-" + UUID.randomUUID()).id(), 80d);
        var afterHandIn = asTeacher(teacher, () -> actions.remind(learner.assignmentId(), List.of(studentId), teacher));
        assertThat(afterHandIn.results()).extracting(r -> r.status()).containsExactly("skipped");
    }

    private <T> T asTeacher(UserAccessContext teacher, Supplier<T> call) {
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, teacher.userId(), "teacher"))) {
            return call.get();
        }
    }

    /** The seeded learner's user stands in as the teacher: a notification needs a real users row as its author. */
    private static UserAccessContext teacher(Learner learner, String classId) {
        return new UserAccessContext(learner.access().userId(), TENANT, List.of(), List.of(classId), null, null);
    }

    private static String suffix(Learner learner) {
        return learner.assignmentId().substring("asg-".length());
    }

    private static String studentId(Learner learner) {
        return "stu-" + suffix(learner);
    }

    private void handIn(Learner learner, String attemptId) {
        handIn(learner, attemptId, null);
    }

    private void handIn(Learner learner, String attemptId, Double percent) {
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, learner.access().userId(), "student"))) {
            tx.executeWithoutResult(status -> {
                var attempt = attemptRepository.findByTenantIdAndId(TENANT, attemptId).orElseThrow();
                attempt.setStatus("submitted");
                attempt.setSubmittedAt(OffsetDateTime.now());
                if (percent != null) attempt.setPercent(percent);
            });
        }
    }

    private record Learner(String assignmentId, UserAccessContext access) {}

    private AttemptResponse start(Learner learner, String key) {
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, learner.access().userId(), "student"))) {
            return tx.execute(status -> attempts.start(learner.access().userId(),
                    new StartAttemptRequest(learner.assignmentId(), QUIZ, "pkg-legacy", "hash-legacy"), key, learner.access()));
        }
    }

    private static List<Object> race(Supplier<Object> left, Supplier<Object> right) {
        CyclicBarrier gate = new CyclicBarrier(2);
        List<CompletableFuture<Object>> calls = new ArrayList<>();
        for (Supplier<Object> call : List.of(left, right)) {
            calls.add(CompletableFuture.supplyAsync(() -> {
                try {
                    gate.await();
                    return call.get();
                } catch (Exception failure) {
                    return failure;
                }
            }));
        }
        return calls.stream().map(CompletableFuture::join).toList();
    }

    private static List<String> ids(List<Object> outcomes) {
        return outcomes.stream().map(outcome -> ((AttemptResponse) outcome).id()).distinct().toList();
    }

    /** Commits one learner and one open assignment under fresh ids so rounds never collide. */
    private Learner seed(String kind) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String userId = "usr-race-" + suffix;
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, userId, "student"))) {
            tx.executeWithoutResult(status -> {
                EducationUnit school = new EducationUnit();
                school.setId("school-" + suffix); school.setTenantId(TENANT); school.setName("Race " + suffix); school.setType("school");
                entityManager.persist(school);
                User user = new User();
                user.setId(userId); user.setTenantId(TENANT); user.setUsername(userId); user.setEmail(userId + "@example.test");
                user.setFullName(userId); user.setStatus("ACTIVE"); user.setMustChangePassword(false);
                user.setIsProfileCompleted(true); user.setRecoveryEmailVerified(false);
                entityManager.persist(user);
                Classroom classroom = new Classroom();
                classroom.setId("class-" + suffix); classroom.setTenantId(TENANT); classroom.setSchoolId("school-" + suffix);
                classroom.setName("6A " + suffix); classroom.setGrade("6"); classroom.setAcademicYear("2026"); classroom.setStatus("active");
                entityManager.persist(classroom);
                Student student = new Student();
                student.setId("stu-" + suffix); student.setTenantId(TENANT); student.setSchoolId("school-" + suffix);
                student.setAcademicClassId("class-" + suffix); student.setStudentCode("RACE-" + suffix); student.setFullName(suffix);
                student.setAuthUserId(userId); student.setStatus("active");
                entityManager.persist(student);
                Assignment assignment = new Assignment();
                assignment.setId("asg-" + suffix); assignment.setTenantId(TENANT); assignment.setAcademicClassId("class-" + suffix);
                assignment.setQuizId(QUIZ); assignment.setStudentIds(List.of("stu-" + suffix)); assignment.setStatus("active");
                assignment.setAssignedBy(userId); assignment.setRecipientMode("students");
                assignment.setDueAt(OffsetDateTime.now().plusDays(1)); if (kind != null) assignment.setKind(kind);
                entityManager.persist(assignment);
                AssignmentResource resource = new AssignmentResource();
                resource.setAssignmentId("asg-" + suffix); resource.setQuizId(QUIZ); resource.setTenantId(TENANT);
                resource.setOrderIndex(0); resource.setCreatedAt(OffsetDateTime.now());
                entityManager.persist(resource);
            });
        }
        return new Learner("asg-" + suffix, new UserAccessContext(userId, TENANT, List.of(), List.of(), null, null));
    }
}
