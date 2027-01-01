package com.erg.ergspringboot.lms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.AttemptResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.StartAttemptRequest;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.SubmitAttemptRequest;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizPackage;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.internal.core.LmsAssignmentService;
import com.erg.ergspringboot.lms.internal.core.LmsAttemptService;
import com.erg.ergspringboot.lms.internal.core.LmsClassroomService;
import com.erg.ergspringboot.lms.internal.core.LmsQuizService;
import com.erg.ergspringboot.lms.internal.core.LmsStudentService;
import com.erg.ergspringboot.lms.internal.attempt.LmsAttemptUseCase;
import com.erg.ergspringboot.lms.internal.quiz.runtime.AttemptEventRecorder;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizAttemptGradingService;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizRuntimePackageService;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;

class LmsAttemptPolicyContractTest {

    private static final OffsetDateTime SERVER_NOW = OffsetDateTime.parse("2026-08-08T09:00:00Z");

    private LmsAttemptFixture fixture;
    private LmsAssignmentService assignments;
    private LmsQuizService quizzes;
    private LmsAttemptService attempts;
    private LmsStudentService students;
    private QuizRuntimePackageService packages;
    private QuizAttemptGradingService grading;

    private LmsAttemptUseCase useCase;

    @BeforeEach
    void setUp() {
        fixture = new LmsAttemptFixture();
        assignments = fixture.assignments; quizzes = fixture.quizzes; attempts = fixture.attempts;
        students = fixture.students; packages = fixture.packages; grading = fixture.grading;
        useCase = fixture.useCase(Clock.fixed(Instant.parse("2026-08-08T09:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void startDerivesPackageAndPolicyFromServerAndReturnsSnapshot() {
        Assignment assignment = assignment();
        assignment.setAssignedBy("teacher-1");
        assignment.setAttemptLimit(2);
        assignment.setKind(Assignment.KIND_TESTING);
        assignment.setMaxDurationMinutes(45);
        assignment.setDueAt(SERVER_NOW.plusHours(2));
        assignment.setOfflineAllowed(true);
        Quiz quiz = quiz();
        QuizPackage pkg = packageEntity();
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(assignment));
        when(packages.startInfo("erg", "quiz-1", null)).thenReturn(QuizStartInfo.of(quiz, pkg));

        AttemptResponse response = useCase.start(
                "student-1", new StartAttemptRequest("assignment-1", "quiz-1", "pkg-server", "hash-server"),
                null, access());

        assertThat(response.packageId()).isEqualTo("pkg-server");
        assertThat(response.packageHash()).isEqualTo("hash-server");
        assertThat(response.policySnapshot()).isNotNull();
        assertThat(response.policySnapshot().teacherId()).isEqualTo("teacher-1");
        assertThat(response.policySnapshot().questionCount()).isEqualTo(2);
        assertThat(response.policySnapshot().durationMinutes()).isEqualTo(45);
        assertThat(response.policySnapshot().deadlineAt()).isEqualTo(SERVER_NOW.plusMinutes(45));
        // Testing allows exactly one attempt whatever the stored limit says (owner rule 02/12/2026).
        assertThat(response.policySnapshot().attemptLimit()).isEqualTo(1);
        assertThat(response.policySnapshot().quizVersionId()).isEqualTo("version-1");
        assertThat(response.policySnapshot().quizVersion()).isEqualTo("7");
        assertThat(response.policySnapshot().offlineAllowed()).isTrue();
    }

    /** The reload on a machine with no stored session: the minutes now come beside the ones the attempt started with. */
    @Test
    void resumingARunningAttemptAlsoSaysTheAssignmentsMinutesNow() {
        Assignment assignment = assignment();
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(assignment));
        // minutes at start, minutes now, what the answer says now, deadline in force
        Object[][] cases = {
            {null, 45, 45, null},
            {60, 10, 10, SERVER_NOW.plusMinutes(60)},
            {45, null, 0, null},
        };
        for (Object[] c : cases) {
            Attempt attempt = attempt();
            Integer started = (Integer) c[0];
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("durationMinutes", started);
            snapshot.put("deadlineAt", started == null ? null : SERVER_NOW.plusMinutes(started).toString());
            attempt.setPolicySnapshot(snapshot);
            assignment.setMaxDurationMinutes((Integer) c[1]);
            when(attempts.findInProgress("erg", "assignment-1", "quiz-1", "student-1")).thenReturn(Optional.of(attempt));
            when(attempts.save(attempt)).thenReturn(attempt);

            var policy = useCase.start("student-1",
                    new StartAttemptRequest("assignment-1", "quiz-1", "package-1", "hash-1"), null, access())
                    .policySnapshot();

            assertThat(policy.currentDurationMinutes()).isEqualTo(c[2]);
            assertThat(policy.durationMinutes()).isEqualTo(started);
            assertThat(policy.deadlineAt()).isEqualTo(c[3]);
        }
    }

    @Test
    void offlinePolicyDefaultsToDenyAndRejectsClientFirstPackages() {
        Assignment assignment = assignment();
        assignment.setOfflineAllowed(true);
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(assignment));
        QuizPackage clientFirst = packageEntity();
        clientFirst.setGradingMode("client-first");
        when(packages.startInfo("erg", "quiz-1", null)).thenReturn(QuizStartInfo.of(quiz(), clientFirst));

        AttemptResponse response = useCase.start(
                "student-1", new StartAttemptRequest("assignment-1", "quiz-1", "pkg-server", "hash-server"),
                null, access());

        assertThat(response.policySnapshot().offlineAllowed()).isFalse();

        Assignment defaultDeny = assignment();
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(defaultDeny));
        clientFirst.setGradingMode("server-authoritative");
        when(packages.startInfo("erg", "quiz-1", null)).thenReturn(QuizStartInfo.of(quiz(), clientFirst));
        AttemptResponse denied = useCase.start(
                "student-1", new StartAttemptRequest("assignment-1", "quiz-1", "pkg-server", "hash-server"),
                null, access());
        assertThat(denied.policySnapshot().offlineAllowed()).isFalse();
    }

    @Test
    void startRejectsClientPackageHashWhenItDoesNotMatchPublishedPackage() {
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(assignment()));
        when(packages.startInfo("erg", "quiz-1", null)).thenReturn(QuizStartInfo.of(quiz(), packageEntity()));

        assertThatThrownBy(() -> useCase.start(
                "student-1", new StartAttemptRequest("assignment-1", "quiz-1", "pkg-server", "hash-client"),
                null, access()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("package contract mismatch");

        verify(attempts, never()).saveAndFlush(any());
    }

    @Test
    void submitPastDeadlineAndGraceStillStoresThePayloadAnswersAsLate() {
        Assignment assignment = assignment();
        assignment.setMaxDurationMinutes(10);
        Attempt attempt = attempt();
        attempt.setStartedAt(SERVER_NOW.minusMinutes(12));
        when(attempts.findByTenantIdAndId("erg", "attempt-1")).thenReturn(Optional.of(attempt));
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(assignment));

        // The client-supplied submittedAt (4h ago) is ignored; server time decides lateness and nothing throws.
        useCase.submit("attempt-1",
                new SubmitAttemptRequest(Map.of("q1", "A"), SERVER_NOW.minusHours(4), "hash-1", "1", Map.of(), List.of()),
                access());

        assertThat(attempt.isLate()).isTrue();
        assertThat(attempt.getSubmittedAt()).isEqualTo(SERVER_NOW);
        verify(attempts).save(attempt);
    }

    @Test
    void submitWithSameIdempotencyKeyReplaysPersistedResultWithoutRegrading() {
        Attempt attempt = attempt();
        attempt.setStatus("submitted");
        attempt.setScore(8d);
        attempt.setMaxScore(10d);
        attempt.setPercent(80d);
        attempt.setPassed(true);
        attempt.setSubmitIdempotencyKey("submit-1");
        when(assignments.findByTenantIdAndId("erg", "assignment-1")).thenReturn(Optional.of(assignment()));
        when(attempts.findByTenantIdAndId("erg", "attempt-1")).thenReturn(Optional.of(attempt));

        var result = useCase.submit(
                "attempt-1",
                new SubmitAttemptRequest(Map.of(), null, "hash-1", "1", Map.of(), List.of(), "submit-1"),
                access());

        assertThat(result.score()).isEqualTo(8d);
        assertThat(result.maxScore()).isEqualTo(10d);
        assertThat(result.percent()).isEqualTo(80d);
        assertThat(result.passed()).isTrue();
        verify(grading, never()).gradeSubmission(any(), any(), any(), any(), any());
        verify(attempts, never()).save(any());
    }

    private Assignment assignment() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-1");
        assignment.setTenantId("erg");
        assignment.setAcademicClassId("");
        assignment.setQuizId("quiz-1");
        assignment.setStatus("active");
        assignment.setStudentIds(List.of("student-1"));
        return assignment;
    }

    private Quiz quiz() {
        Quiz quiz = new Quiz();
        quiz.setId("quiz-1");
        quiz.setTenantId("erg");
        quiz.setKind("test");
        return quiz;
    }

    private QuizPackage packageEntity() {
        QuizPackage pkg = new QuizPackage();
        pkg.setId("pkg-server");
        pkg.setTenantId("erg");
        pkg.setQuizId("quiz-1");
        pkg.setQuizVersionId("version-1");
        pkg.setQuizVersion("7");
        pkg.setContentHash("hash-server");
        pkg.setGradingMode("server-authoritative");
        pkg.setPackageJson(Map.of("quiz", Map.of("sections", List.of(
                Map.of("questions", List.of("q1", "q2"))))));
        return pkg;
    }

    private Attempt attempt() {
        Attempt attempt = new Attempt();
        attempt.setId("attempt-1");
        attempt.setTenantId("erg");
        attempt.setAssignmentId("assignment-1");
        attempt.setQuizId("quiz-1");
        attempt.setStudentId("student-1");
        attempt.setPackageId("package-1");
        attempt.setPackageHash("hash-1");
        attempt.setStatus("in_progress");
        attempt.setAnswers(new LinkedHashMap<>());
        attempt.setStartedAt(SERVER_NOW);
        return attempt;
    }

    private UserAccessContext access() {
        return new UserAccessContext("student-1", "erg", List.of("*"), List.of("*"), null, null);
    }
}
