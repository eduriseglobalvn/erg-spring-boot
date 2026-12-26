package com.erg.ergspringboot.lms.internal.quiz.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lcms.persistence.quiz.runtime.AttemptAnswerRow;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestion;
import com.erg.ergspringboot.lcms.persistence.quiz.runtime.AttemptAnswerRowRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.runtime.StudentProgressRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestionRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class QuizAttemptGradingServiceTest {
    private final QuizVersionRepository versions = mock(QuizVersionRepository.class);
    private final QuizVersionQuestionRepository questions = mock(QuizVersionQuestionRepository.class);
    private final AttemptAnswerRowRepository rows = mock(AttemptAnswerRowRepository.class);
    private QuizAttemptGradingService service;

    @BeforeEach
    void setUp() {
        service = new QuizAttemptGradingService(versions, questions, rows, mock(StudentProgressRepository.class), new GradingEngine());
    }

    @Test
    void passThresholdComesFromVersionSettingsInsteadOfFixedFiftyPercent() {
        QuizVersion version = new QuizVersion();
        version.setRuntimeQuiz(Map.of("settings", Map.of("runtime", Map.of("passPercent", 80))));
        when(versions.findById("ver-1")).thenReturn(Optional.of(version));
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1"))
                .thenReturn(List.of(choice("vq-1", "q1"), choice("vq-2", "q2"), choice("vq-3", "q3")));
        when(rows.findByAttemptIdAndQuizVersionQuestionIdIn(eq("att-1"), anyCollection())).thenReturn(List.of());

        var graded = service.gradeSubmission("erg", "att-1", "ver-1", Map.of(
                "q1", Map.of("choiceId", "b"), "q2", Map.of("choiceId", "b"), "q3", Map.of("choiceId", "a"))).orElseThrow();

        assertThat(graded.percent()).isBetween(66.0, 67.0);
        assertThat(graded.passed()).isFalse();
    }

    @Test
    void passMarkSavedAsPassingRateCounts() {
        QuizVersion version = new QuizVersion();
        version.setRuntimeQuiz(Map.of("settings", Map.of("runtime", Map.of("passingRate", 80))));
        when(versions.findById("ver-1")).thenReturn(Optional.of(version));
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1")).thenReturn(List.of());

        assertThat(service.totals("ver-1", BigDecimal.valueOf(79), BigDecimal.valueOf(100), false, 1, 1).passed()).isFalse();
        assertThat(service.totals("ver-1", BigDecimal.valueOf(80), BigDecimal.valueOf(100), false, 1, 1).passed()).isTrue();
    }

    @Test
    void passMarkIsComparedExactlyNotThroughDoubleRounding() {
        QuizVersion version = new QuizVersion();
        version.setRuntimeQuiz(Map.of("settings", Map.of("runtime", Map.of("passPercent", 57))));
        when(versions.findById("ver-1")).thenReturn(Optional.of(version));
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1")).thenReturn(List.of());

        assertThat(service.totals("ver-1", BigDecimal.valueOf(57), BigDecimal.valueOf(100), false, 1, 1).passed()).isTrue();
        assertThat(service.totals("ver-1", new BigDecimal("56.99"), BigDecimal.valueOf(100), false, 1, 1).passed()).isFalse();
        // 56.996 is shown as 57.0 (two decimals), so it passes a 57% mark
        assertThat(service.totals("ver-1", new BigDecimal("56.996"), BigDecimal.valueOf(100), false, 1, 1).passed()).isTrue();
        assertThat(service.totals("ver-1", new BigDecimal("56.994"), BigDecimal.valueOf(100), false, 1, 1).passed()).isFalse();
        version.setRuntimeQuiz(Map.of("settings", Map.of("runtime", Map.of("passPercent", 29))));
        // distinct tenant-less cache key per version id so the new pass mark is read
        when(versions.findById("ver-2")).thenReturn(Optional.of(version));
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-2")).thenReturn(List.of());
        assertThat(service.totals("ver-2", BigDecimal.valueOf(29), BigDecimal.valueOf(100), false, 1, 1).passed()).isTrue();
    }

    @Test
    void submitsOfOnePublishedVersionReadItsQuestionsAndPassMarkOncePerTenant() {
        when(versions.findById("ver-1")).thenReturn(Optional.empty());
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1")).thenReturn(List.of(choice("vq-1", "q1")));
        when(rows.findByAttemptIdAndQuizVersionQuestionIdIn(any(), anyCollection())).thenReturn(List.of());

        for (String tenant : List.of("tenant-a", "tenant-a", "tenant-b")) {
            try (var scope = TenantContext.scope(TenantContext.of(tenant, "usr-1", "student"))) {
                assertThat(service.runtimeQuestionIds("ver-1")).containsExactly("q1");
                assertThat(service.gradeSubmission(tenant, "att-" + tenant, "ver-1", Map.of("q1", Map.of("choiceId", "b")))).isPresent();
            }
        }

        verify(questions, times(2)).findByQuizVersionIdOrderByOrderIndexAsc("ver-1");
        verify(versions, times(2)).findById("ver-1");
    }

    @Test
    void manualGradeRecomputesTotalsAndClearsPendingFlag() {
        when(versions.findById("ver-1")).thenReturn(Optional.empty());
        QuizVersionQuestion essay = choice("vq-essay", "essay-1");
        essay.setKind("essay");
        essay.setGradingPolicy("manual");
        essay.setPoints(BigDecimal.valueOf(2));
        QuizVersionQuestion auto = choice("vq-1", "q1");
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1")).thenReturn(List.of(auto, essay));
        AttemptAnswerRow autoRow = row("vq-1", BigDecimal.ONE, false);
        AttemptAnswerRow essayRow = row("vq-essay", BigDecimal.ZERO, true);
        when(rows.findByAttemptIdAndQuizVersionQuestionIdIn(eq("att-1"), anyCollection())).thenReturn(List.of(autoRow, essayRow));
        when(rows.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var graded = service.gradeManualAnswer("erg", "att-1", "ver-1", "essay-1", BigDecimal.valueOf(2), "teacher-1");

        assertThat(graded.needsManualGrade()).isFalse();
        assertThat(graded.score()).isEqualByComparingTo("3");
        assertThat(graded.maxScore()).isEqualByComparingTo("3");
        assertThat(graded.passed()).isTrue();
        assertThat(essayRow.getNeedsManualGrade()).isFalse();
        assertThat(essayRow.getGradedBy()).isEqualTo("teacher-1");
        assertThatThrownBy(() -> service.gradeManualAnswer("erg", "att-1", "ver-1", "essay-1", BigDecimal.TEN, "teacher-1"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void likertSurveyEarnsNothingAndAddsNothingToTheMaximum() {
        when(versions.findById("ver-1")).thenReturn(Optional.empty());
        QuizVersionQuestion likert = choice("vq-likert", "likert-1");
        likert.setKind("likert_scale");
        likert.setGradingPolicy("survey");
        likert.setPoints(BigDecimal.valueOf(5));
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1")).thenReturn(List.of(choice("vq-1", "q1"), likert));
        when(rows.findByAttemptIdAndQuizVersionQuestionIdIn(eq("att-1"), anyCollection())).thenReturn(List.of());

        var graded = service.gradeSubmission("erg", "att-1", "ver-1", Map.of(
                "q1", Map.of("choiceId", "b"), "likert-1", Map.of("likertResponses", Map.of("row-1", "scale-4")))).orElseThrow();

        assertThat(graded.score()).isEqualByComparingTo("1");
        assertThat(graded.maxScore()).isEqualByComparingTo("1");
        assertThat(graded.percent()).isEqualTo(100.0);
        var saved = org.mockito.ArgumentCaptor.<List<AttemptAnswerRow>>captor();
        verify(rows).saveAll(saved.capture());
        AttemptAnswerRow likertRow = saved.getValue().stream()
                .filter(row -> "vq-likert".equals(row.getQuizVersionQuestionId())).findFirst().orElseThrow();
        assertThat(likertRow.getCorrect()).isNull();
        assertThat(likertRow.getAwardedPoints()).isEqualByComparingTo("0");
        assertThat(likertRow.getMaxPoints()).isEqualByComparingTo("0");
    }

    @Test
    void liveTallyCountsAnsweredAutoQuestionsWithoutWritingAnything() {
        when(versions.findById("ver-1")).thenReturn(Optional.empty());
        QuizVersionQuestion essay = choice("vq-essay", "essay-1");
        essay.setGradingPolicy("manual");
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-1"))
                .thenReturn(List.of(choice("vq-1", "q1"), choice("vq-2", "q2"), choice("vq-3", "q3"), essay));

        var tally = service.liveTally("ver-1", Map.of(
                "q1", Map.of("choiceId", "b"), "q2", Map.of("choiceId", "a"), "essay-1", "free text")).orElseThrow();

        // q3 unanswered and the essay (manual) count in neither tally; total is every question of the version.
        // marks: one character per question in version order.
        assertThat(tally).isEqualTo(new QuizAttemptGradingService.LiveTally(1, 1, 4, "cw-p"));
        verify(rows, times(0)).saveAll(any());
        assertThat(service.liveTally(null, Map.of())).isEmpty();
    }

    @Test
    void liveTallyNeverThrowsIntoTheStudentsTransaction() {
        when(versions.findById("ver-x")).thenThrow(new IllegalStateException("db down"));
        when(questions.findByQuizVersionIdOrderByOrderIndexAsc("ver-x")).thenThrow(new IllegalStateException("db down"));

        assertThat(service.liveTally("ver-x", Map.of("q1", Map.of("choiceId", "b")))).isEmpty();
    }

    private QuizVersionQuestion choice(String id, String runtimeId) {
        QuizVersionQuestion question = new QuizVersionQuestion();
        question.setId(id);
        question.setRuntimeQuestionId(runtimeId);
        question.setKind("single_choice");
        question.setGradingPolicy("auto");
        question.setPoints(BigDecimal.ONE);
        question.setAnswerKey(Map.of("correctChoiceId", "b"));
        return question;
    }

    private AttemptAnswerRow row(String questionId, BigDecimal awarded, boolean manual) {
        AttemptAnswerRow row = new AttemptAnswerRow();
        row.setAttemptId("att-1");
        row.setQuizVersionQuestionId(questionId);
        row.setAwardedPoints(awarded);
        row.setNeedsManualGrade(manual);
        return row;
    }
}
