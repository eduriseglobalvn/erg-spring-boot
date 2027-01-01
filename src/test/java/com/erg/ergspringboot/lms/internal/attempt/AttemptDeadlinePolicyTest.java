package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AttemptDeadlinePolicyTest {
    private static final OffsetDateTime DUE = OffsetDateTime.of(2026, 11, 4, 10, 0, 0, 0, ZoneOffset.UTC);

    @Test
    void corruptSnapshotDeadlineFallsBackToTheAssignmentDeadline() {
        Assignment assignment = new Assignment();
        assignment.setDueAt(DUE);
        Attempt attempt = new Attempt();
        attempt.setId("att-1");
        attempt.setPolicySnapshot(Map.of("deadlineAt", "not-a-date"));

        var policy = new AttemptDeadlinePolicy(Duration.ZERO);

        assertThat(policy.effectiveDeadline(attempt, assignment)).isEqualTo(DUE);
        assertThat(policy.isExpired(attempt, assignment, DUE.plusMinutes(1))).isTrue();
    }

    @Test
    void shortenedLiveDeadlineNeverCutsARunningAttemptShort() {
        Assignment assignment = new Assignment();
        assignment.setDueAt(DUE.minusHours(2));
        Attempt attempt = new Attempt();
        attempt.setPolicySnapshot(Map.of("deadlineAt", DUE.toString()));

        assertThat(new AttemptDeadlinePolicy(Duration.ZERO).effectiveDeadline(attempt, assignment)).isEqualTo(DUE);
    }

    @Test
    void extendedLiveDeadlineLiftsARunningAttempt() {
        Assignment assignment = new Assignment();
        assignment.setDueAt(DUE.plusDays(1));
        Attempt attempt = new Attempt();
        attempt.setPolicySnapshot(Map.of("deadlineAt", DUE.toString()));

        var policy = new AttemptDeadlinePolicy(Duration.ZERO);

        assertThat(policy.effectiveDeadline(attempt, assignment)).isEqualTo(DUE.plusDays(1));
        assertThat(policy.isLate(attempt, assignment, DUE.plusHours(1))).isFalse();
    }

    @Test
    void attemptOwnDurationStillCapsAnExtendedDeadline() {
        Assignment assignment = new Assignment();
        assignment.setDueAt(DUE.plusDays(1));
        assignment.setMaxDurationMinutes(30);
        Attempt attempt = new Attempt();
        attempt.setStartedAt(DUE.minusMinutes(30));
        attempt.setPolicySnapshot(Map.of("deadlineAt", DUE.toString(), "durationMinutes", 30));

        assertThat(new AttemptDeadlinePolicy(Duration.ZERO).effectiveDeadline(attempt, assignment)).isEqualTo(DUE);
    }

    @Test
    void longerDurationLiftsARunningAttemptAndShorterOneDoesNotCutIt() {
        Assignment assignment = new Assignment();
        Attempt attempt = new Attempt();
        attempt.setStartedAt(DUE.minusMinutes(30));
        attempt.setPolicySnapshot(Map.of("deadlineAt", DUE.toString(), "durationMinutes", 30));
        var policy = new AttemptDeadlinePolicy(Duration.ZERO);

        assignment.setMaxDurationMinutes(45);
        assertThat(policy.effectiveDeadline(attempt, assignment)).isEqualTo(DUE.plusMinutes(15));
        assignment.setMaxDurationMinutes(10);
        assertThat(policy.effectiveDeadline(attempt, assignment)).isEqualTo(DUE);
        // 0 is how the teacher removes the limit: running attempts get unlimited time.
        assignment.setMaxDurationMinutes(0);
        assertThat(policy.effectiveDeadline(attempt, assignment)).isNull();
    }

    @Test
    void attemptStartedWithoutALimitIsNeverCutByALaterOne() {
        Assignment assignment = new Assignment();
        assignment.setMaxDurationMinutes(20);
        Attempt attempt = new Attempt();
        attempt.setStartedAt(DUE.minusHours(1));
        java.util.HashMap<String, Object> snapshot = new java.util.HashMap<>();
        snapshot.put("deadlineAt", null);
        attempt.setPolicySnapshot(snapshot);

        var policy = new AttemptDeadlinePolicy(Duration.ZERO);
        assertThat(policy.effectiveDeadline(attempt, assignment)).isNull();
        assertThat(policy.isExpired(attempt, assignment, DUE)).isFalse();
    }

    @Test
    void legacyAttemptWithoutSnapshotUsesTheLiveDeadline() {
        Assignment assignment = new Assignment();
        assignment.setMaxDurationMinutes(20);
        Attempt attempt = new Attempt();
        attempt.setStartedAt(DUE);

        assertThat(new AttemptDeadlinePolicy(Duration.ZERO).effectiveDeadline(attempt, assignment)).isEqualTo(DUE.plusMinutes(20));
    }

    @Test
    void attemptCutShortByTheTeacherIsLateOnlyAfterTheGraceAndNotOnceReopened() {
        Assignment assignment = new Assignment();
        assignment.setDueAt(DUE);
        Attempt attempt = new Attempt();
        attempt.setPolicySnapshot(Map.of("deadlineAt", DUE.toString(), "endedByTeacher", true));
        var policy = new AttemptDeadlinePolicy(Duration.ofSeconds(90));

        assertThat(policy.isExpired(attempt, assignment, DUE.plusSeconds(91))).isTrue();
        assertThat(policy.isLate(attempt, assignment, DUE.plusSeconds(5))).isFalse();
        assertThat(policy.isLate(attempt, assignment, DUE.plusSeconds(91))).isTrue();

        assignment.setDueAt(DUE.plusDays(1));
        assertThat(policy.cutShort(attempt, assignment)).isFalse();
        assertThat(policy.isLate(attempt, assignment, DUE.plusDays(1).plusSeconds(5))).isTrue();
    }

    @Test
    void aDeadlineMovedLaterTheSameDayOpensAnExpiredAssignmentAgain() {
        Assignment assignment = new Assignment();
        assignment.setDueAt(DUE);
        var policy = new AttemptDeadlinePolicy(Duration.ZERO);
        OffsetDateTime now = DUE.plusHours(1);

        assertThatThrownBy(() -> policy.ensureOpen(assignment, now)).hasMessage("Bài này đã hết hạn nộp.");
        assignment.setDueAt(DUE.plusHours(10));
        assertThatCode(() -> policy.ensureOpen(assignment, now)).doesNotThrowAnyException();
    }
}
