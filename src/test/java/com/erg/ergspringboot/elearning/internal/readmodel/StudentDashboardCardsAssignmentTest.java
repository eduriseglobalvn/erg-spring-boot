package com.erg.ergspringboot.elearning.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardAssignmentCardResponse;
import com.erg.ergspringboot.lms.persistence.projection.StudentDashboardAssignmentProjection;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class StudentDashboardCardsAssignmentTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-12T10:00:00+07:00");

    private static StudentDashboardAssignmentProjection projection(OffsetDateTime dueAt, String latestStatus, Double handedInPercent,
                                                                   OffsetDateTime handedInAt, Boolean late, String kind) {
        return new StudentDashboardAssignmentProjection("a1", "c1", "q1", "math", "Toán", "Bài 1", dueAt, "active", NOW.minusDays(3),
                "t1", latestStatus, 50D, handedInAt, NOW.minusDays(1), handedInPercent, handedInAt,
                15, "Cô Lan", kind, 20, 2L, 72.5, 100D, 22, late, 12, 20, 18L, 90D, null);
    }

    @Test
    void notHandedInYetShowsProgressAndXpStillToEarn() {
        StudentDashboardAssignmentCardResponse card = StudentDashboardCards.toAssignmentCard(
                projection(NOW.plusDays(1), "in_progress", null, null, null, "train"), NOW);
        assertThat(card.subjectName()).isEqualTo("Toán");
        assertThat(card.teacherName()).isEqualTo("Cô Lan");
        assertThat(card.questionCount()).isEqualTo(20);
        assertThat(card.estimatedMinutes()).isEqualTo(15);
        assertThat(card.kind()).isEqualTo("PRACTICE");
        assertThat(card.answeredCount()).isEqualTo(12);
        assertThat(card.xpReward()).isEqualTo(2 * 100 + 30 + 20); // topic (fallback price) + bonus from 90% + speed + on time
        assertThat(card.onTime()).isNull();
        assertThat(card.closed()).isFalse();
        assertThat(card.attemptCount()).isEqualTo(2);
        assertThat(card.correctCount()).isNull();
        assertThat(card.lateSubmitUntil()).isNull();
    }

    @Test
    void handedInKeepsRawScoreOnTimeMarginAndNoMoreXp() {
        OffsetDateTime due = NOW.plusDays(4);
        StudentDashboardAssignmentCardResponse card = StudentDashboardCards.toAssignmentCard(
                // Read after the test window: a Kiểm tra score is only shown then (BUG-098).
                projection(due, "submitted", 72.5, NOW.minusHours(1), false, "test"), due.plusMinutes(2));
        assertThat(card.kind()).isEqualTo("TEST");
        assertThat(card.resultsAvailableAt()).isNull();
        assertThat(card.answeredCount()).isNull();
        assertThat(card.score()).isEqualTo(72.5);
        assertThat(card.maxScore()).isEqualTo(100D);
        assertThat(card.totalQuestions()).isEqualTo(22);
        assertThat(card.correctCount()).isEqualTo(18);
        assertThat(card.onTime()).isTrue();
        assertThat(card.minutesBeforeDue()).isEqualTo(4 * 24 * 60 + 60);
        assertThat(card.xpReward()).isZero();
    }

    @Test
    void testScoreIsHiddenUntilTheClassWindowEnds() {
        OffsetDateTime due = NOW.plusHours(2);
        StudentDashboardAssignmentCardResponse card = StudentDashboardCards.toAssignmentCard(
                projection(due, "submitted", 72.5, NOW.minusHours(1), false, "test"), NOW);
        assertThat(card.resultsAvailableAt()).isEqualTo(due.plusSeconds(90));
        assertThat(card.score()).isNull();
        assertThat(card.maxScore()).isNull();
        assertThat(card.correctCount()).isNull();
        assertThat(card.scorePercent()).isNull();
        assertThat(card.bestScorePercent()).isNull();
        assertThat(card.submittedAt()).isNotNull();

        StudentDashboardAssignmentCardResponse practice = StudentDashboardCards.toAssignmentCard(
                projection(due, "submitted", 72.5, NOW.minusHours(1), false, "train"), NOW);
        assertThat(practice.resultsAvailableAt()).isNull();
        assertThat(practice.score()).isEqualTo(72.5);
    }

    @Test
    void pastDueIsClosedAndLateHandInIsNotOnTime() {
        StudentDashboardAssignmentCardResponse open = StudentDashboardCards.toAssignmentCard(
                projection(NOW.minusDays(1), null, null, null, null, "train"), NOW);
        assertThat(open.closed()).isTrue();
        assertThat(open.xpReward()).isEqualTo(2 * 100 + 30); // no on-time bonus any more
        StudentDashboardAssignmentCardResponse late = StudentDashboardCards.toAssignmentCard(
                projection(NOW.minusDays(1), "submitted", 50D, NOW.minusHours(1), true, "train"), NOW);
        assertThat(late.onTime()).isFalse();
        assertThat(late.minutesBeforeDue()).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "null", value = {
            "submitted,true", "needs_review,true", "review_required,true", "graded,true", "completed,true",
            "GRADED,true", "in_progress,false", "started,false", "done,false", "null,false"})
    void handedInFlagFollowsTheServerHandedInStates(String latestStatus, boolean handedIn) {
        StudentDashboardAssignmentCardResponse card = StudentDashboardCards.toAssignmentCard(
                projection(NOW.plusDays(1), latestStatus, null, null, null, "train"), NOW);
        assertThat(card.handedIn()).isEqualTo(handedIn);
    }

    @Test
    void assignedAtIsCreationTimeOrALaterOpenTime() {
        OffsetDateTime created = NOW.minusDays(5);
        StudentDashboardAssignmentProjection base = projection(NOW.plusDays(1), "in_progress", null, null, null, "train");
        assertThat(StudentDashboardCards.assignedAt(base)).isNull();
        assertThat(StudentDashboardCards.assignedAt(withTimes(base, null, created))).isEqualTo(created);
        assertThat(StudentDashboardCards.assignedAt(withTimes(base, created.minusDays(1), created))).isEqualTo(created);
        assertThat(StudentDashboardCards.assignedAt(withTimes(base, NOW.minusDays(1), created))).isEqualTo(NOW.minusDays(1));
        assertThat(StudentDashboardCards.toAssignmentCard(withTimes(base, null, created), NOW).assignedAt()).isEqualTo(created);
    }

    private static StudentDashboardAssignmentProjection withTimes(StudentDashboardAssignmentProjection p, OffsetDateTime startAt, OffsetDateTime createdAt) {
        return new StudentDashboardAssignmentProjection(p.assignmentId(), p.academicClassId(), p.quizId(), p.subjectId(), p.subjectName(),
                p.title(), p.dueAt(), p.status(), p.assignmentUpdatedAt(), p.latestAttemptId(), p.latestAttemptStatus(),
                p.latestAttemptPercent(), p.latestAttemptSubmittedAt(), p.latestAttemptUpdatedAt(), p.handedInPercent(), p.handedInAt(),
                p.maxDurationMinutes(), p.teacherName(), p.kind(), p.questionCount(), p.attemptCount(), p.handedInScore(),
                p.handedInMaxScore(), p.handedInTotalQuestions(), p.handedInLate(), p.latestAnsweredCount(), p.latestTotalQuestions(),
                p.handedInCorrectCount(), p.bestPercent(), startAt, createdAt);
    }
}
