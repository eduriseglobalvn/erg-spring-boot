package com.erg.ergspringboot.lcms.quiz.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuizRepository;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class QuizSharingServiceTest {

    private final QuizRepository quizzes = mock(QuizRepository.class);
    private final MethodAuthorizationEvaluator authorization = mock(MethodAuthorizationEvaluator.class);
    private final QuizSharingService service = new QuizSharingService(quizzes, authorization);

    private Quiz quiz(String owner, String sharing, boolean published) {
        Quiz quiz = new Quiz();
        quiz.setId("quiz-1");
        quiz.setTenantId("t");
        quiz.setOwnerUserId(owner);
        quiz.setSharing(sharing);
        quiz.setStatus(published ? "published" : "draft");
        quiz.setCurrentVersionId(published ? "v1" : null);
        when(quizzes.findByIdAndTenantId("quiz-1", "t")).thenReturn(Optional.of(quiz));
        return quiz;
    }

    private void curator(boolean value) {
        when(authorization.isAllowedAny(any(), any(String[].class))).thenReturn(value);
    }

    @Test
    void everyoneSeesSharedQuizzesOwnersSeeTheirsAndCuratorsSeeProposals() {
        assertThat(QuizSharingService.visible("SHARED", "a", "b", false)).isTrue();
        assertThat(QuizSharingService.visible(null, "a", "b", false)).isTrue();
        assertThat(QuizSharingService.visible("PRIVATE", "a", "a", false)).isTrue();
        assertThat(QuizSharingService.visible("PRIVATE", "a", "b", false)).isFalse();
        assertThat(QuizSharingService.visible("PRIVATE", "a", "b", true)).isFalse();
        assertThat(QuizSharingService.visible("PENDING", "a", "b", false)).isFalse();
        assertThat(QuizSharingService.visible("PENDING", "a", "b", true)).isTrue();
    }

    @Test
    void aTeacherEditsOnlyTheirOwnQuizUntilItIsProposed() {
        curator(false);
        quiz("teacher-a", "PRIVATE", false);
        service.requireEditable("t", "teacher-a", "quiz-1");
        assertThatThrownBy(() -> service.requireEditable("t", "teacher-b", "quiz-1")).isInstanceOf(ForbiddenException.class);

        quiz("teacher-a", "PENDING", true);
        assertThatThrownBy(() -> service.requireEditable("t", "teacher-a", "quiz-1")).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aCuratorEditsAnyQuiz() {
        curator(true);
        quiz("teacher-a", "PENDING", true);
        service.requireEditable("t", "admin", "quiz-1");
    }

    @Test
    void aTeacherQuizStartsPrivateAndACuratorQuizStaysShared() {
        curator(false);
        Quiz mine = quiz("teacher-a", "SHARED", false);
        service.onCreated("t", "quiz-1");
        assertThat(mine.getSharing()).isEqualTo("PRIVATE");

        curator(true);
        Quiz theirs = quiz("admin", "SHARED", false);
        service.onCreated("t", "quiz-1");
        assertThat(theirs.getSharing()).isEqualTo("SHARED");
    }

    @Test
    void theOwnerProposesAPublishedQuizAndACuratorDecides() {
        curator(false);
        quiz("teacher-a", "PRIVATE", false);
        assertThatThrownBy(() -> service.propose("t", "teacher-a", "quiz-1")).isInstanceOf(BadRequestException.class);

        Quiz quiz = quiz("teacher-a", "REJECTED", true);
        assertThatThrownBy(() -> service.propose("t", "teacher-b", "quiz-1")).isInstanceOf(ForbiddenException.class);
        assertThat(service.propose("t", "teacher-a", "quiz-1").sharing()).isEqualTo("PENDING");
        assertThatThrownBy(() -> service.review("t", "quiz-1", true, null)).isInstanceOf(ForbiddenException.class);

        curator(true);
        assertThatThrownBy(() -> service.review("t", "quiz-1", false, " ")).isInstanceOf(BadRequestException.class);
        assertThat(service.review("t", "quiz-1", false, "Câu 3 sai đáp án").note()).isEqualTo("Câu 3 sai đáp án");
        assertThat(quiz.getSharing()).isEqualTo("REJECTED");

        quiz.setSharing("PENDING");
        assertThat(service.review("t", "quiz-1", true, null).sharing()).isEqualTo("SHARED");
        assertThat(quiz.getSharingNote()).isNull();
    }

    @Test
    void nobodyAssignsAnotherTeachersPrivateQuiz() {
        curator(false);
        quiz("teacher-a", "PRIVATE", true);
        service.requireVisible("t", "teacher-a", "quiz-1");
        assertThatThrownBy(() -> service.requireVisible("t", "teacher-b", "quiz-1")).isInstanceOf(ForbiddenException.class);
    }
}
