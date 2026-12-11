package com.erg.ergspringboot.lms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.ContentScope;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizDetailResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizPackageResponse;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.QuizResponse;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.internal.resource.LmsResourceQueryUseCase;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AssignmentResource;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** (a)/SQ-06/N3: learners only get packages of assigned quizzes, pinned version, without answer key. */
class LmsLearnerPackageAccessTest {
    private LmsAttemptFixture fixture;
    private LmsResourceQueryUseCase resources;
    private final UserAccessContext learner = new UserAccessContext("usr-1", "erg", List.of(), List.of(), null, null);

    @BeforeEach
    void setUp() {
        fixture = new LmsAttemptFixture();
        resources = new LmsResourceQueryUseCase(fixture.quizzes, fixture.packages, fixture.policy, fixture.permissions);
        Quiz quiz = new Quiz();
        quiz.setId("quiz-1");
        quiz.setTenantId("erg");
        when(fixture.quizzes.findByTenantIdAndId("erg", "quiz-1")).thenReturn(Optional.of(quiz));
        // The recipient rule is one SQL exists query now; asg-1 distributes quiz-1 to usr-1, nothing else does.
        when(fixture.assignments.existsVisibleQuizForLearner("erg", "quiz-1", "asg-1", null, null, "usr-1")).thenReturn(true);
    }

    @Test
    void learnerCannotLoadPackageOfUnassignedQuiz() {
        when(fixture.packages.activePackage("erg", "quiz-1")).thenReturn(Optional.of(packageWithKey()));

        assertThatThrownBy(() -> resources.getQuizPackage("quiz-1", null, learner)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void selfPracticeQuizOfTheClassLoadsWithoutAnAssignment() {
        var policy = org.mockito.Mockito.mock(LmsAssignmentAccessPolicy.class);
        var student = new com.erg.ergspringboot.lms.persistence.Student();
        when(policy.learner("erg", "usr-1")).thenReturn(Optional.of(student));
        when(policy.selfPracticeQuizIds("erg", student)).thenReturn(List.of("quiz-1"));
        when(fixture.packages.activePackage("erg", "quiz-1")).thenReturn(Optional.of(packageWithKey(null)));
        resources = new LmsResourceQueryUseCase(fixture.quizzes, fixture.packages, policy, fixture.permissions);

        assertThat(resources.getQuizPackage("quiz-1", null, learner).answerKey()).isNotEmpty();
        when(policy.selfPracticeQuizIds("erg", student)).thenReturn(List.of());
        assertThatThrownBy(() -> resources.getQuizPackage("quiz-1", null, learner)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void assignedLearnerGetsPinnedVersionWithoutAnswerKey() {
        Assignment assignment = assignment(false);
        assignment.setKind(Assignment.KIND_TESTING); // the assignment's kind, not the package mode, decides (owner rule 02/12/2026)
        when(fixture.assignments.findByTenantIdAndId("erg", "asg-1")).thenReturn(Optional.of(assignment));
        AssignmentResource resource = new AssignmentResource();
        resource.setAssignmentId("asg-1");
        resource.setQuizId("quiz-1");
        resource.setQuizVersionId("ver-1");
        when(fixture.resources.findByTenantIdAndAssignmentIdAndQuizId("erg", "asg-1", "quiz-1")).thenReturn(Optional.of(resource));
        when(fixture.packages.packageForVersion("erg", "quiz-1", "ver-1")).thenReturn(Optional.of(packageWithKey("test")));

        QuizPackageResponse response = resources.getQuizPackage("quiz-1", "asg-1", learner);

        assertThat(response.answerKey()).isEmpty();
        // The client echoes this id back when it starts an attempt; stripping the key must not drop it.
        assertThat(response.id()).isEqualTo("pkg-1");
    }

    @Test
    void practiceQuizKeepsTheAnswerKeySoTheBrowserCanGradeEachStep() {
        when(fixture.assignments.findByTenantIdAndId("erg", "asg-1")).thenReturn(Optional.of(assignment(false)));
        AssignmentResource resource = new AssignmentResource();
        resource.setAssignmentId("asg-1");
        resource.setQuizId("quiz-1");
        resource.setQuizVersionId("ver-1");
        when(fixture.resources.findByTenantIdAndAssignmentIdAndQuizId("erg", "asg-1", "quiz-1")).thenReturn(Optional.of(resource));
        // kind == null is what an unlabelled package carries; the player runs it as practice, so the key must be present.
        when(fixture.packages.packageForVersion("erg", "quiz-1", "ver-1")).thenReturn(Optional.of(packageWithKey(null)));

        assertThat(resources.getQuizPackage("quiz-1", "asg-1", learner).answerKey()).containsKey("q1");
    }

    @Test
    void answerKeyIsOnlyReturnedWhenAssignmentExplicitlyAllowsOfflineGrading() {
        when(fixture.assignments.findByTenantIdAndId("erg", "asg-1")).thenReturn(Optional.of(assignment(true)));
        when(fixture.packages.activePackage("erg", "quiz-1")).thenReturn(Optional.of(packageWithKey()));

        assertThat(resources.getQuizPackage("quiz-1", "asg-1", learner).answerKey()).containsKey("q1");
    }

    @Test
    void authoringReaderKeepsTheActivePackageView() {
        when(fixture.permissions.hasAny("lms.quiz.read", "*")).thenReturn(true);
        when(fixture.packages.activePackage("erg", "quiz-1")).thenReturn(Optional.of(packageWithKey()));

        assertThat(resources.getQuizPackage("quiz-1", null, learner).answerKey()).containsKey("q1");
    }

    @Test
    void teacherCannotReadAnotherTeachersQuizButThePublisherCan() {
        var versions = org.mockito.Mockito.mock(com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository.class);
        resources = new LmsResourceQueryUseCase(fixture.quizzes, fixture.packages, fixture.policy, fixture.permissions, versions);
        when(fixture.permissions.hasAny("lms.quiz.read", "*")).thenReturn(true);
        when(fixture.packages.activePackage("erg", "quiz-1")).thenReturn(Optional.of(packageWithKey()));
        when(versions.countTeacherQuizzesNotOwnedBy("erg", List.of("quiz-1"), "usr-1")).thenReturn(1L);

        assertThatThrownBy(() -> resources.getQuizPackage("quiz-1", null, learner))
                .isInstanceOf(com.erg.ergspringboot.exception.ResourceNotFoundException.class);

        when(fixture.permissions.hasAny("lms.quiz.publish", "*")).thenReturn(true);
        assertThat(resources.getQuizPackage("quiz-1", null, learner).answerKey()).containsKey("q1");
    }

    private Assignment assignment(boolean offline) {
        Assignment assignment = new Assignment();
        assignment.setId("asg-1");
        assignment.setTenantId("erg");
        assignment.setQuizId("quiz-1");
        assignment.setStatus("active");
        assignment.setStudentIds(List.of("usr-1"));
        assignment.setOfflineAllowed(offline);
        return assignment;
    }

    private QuizPackageResponse packageWithKey() {
        return packageWithKey("test");
    }

    private QuizPackageResponse packageWithKey(String kind) {
        QuizResponse quiz = new QuizResponse("quiz-1", new ContentScope(null, null), "Quiz", kind, null, null,
                List.of(), List.of(), "published", 1, "hash", null, null);
        return new QuizPackageResponse(1, "hash", "hash", "sig", "client-first",
                new QuizDetailResponse(quiz, List.of(), Map.of(), Map.of(), Map.of()), Map.of("q1", Map.of("correctChoiceId", "a")), "pkg-1");
    }
}
