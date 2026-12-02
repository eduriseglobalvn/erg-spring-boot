package com.erg.ergspringboot.lms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.LmsAttemptLogOperations.AttemptLogResponse;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AttemptLogRepository;
import com.erg.ergspringboot.lms.persistence.projection.AttemptLogProjection;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

class LmsAttemptLogOperationsTest {

    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 12, 2, 8, 0, 0, 0, ZoneOffset.UTC);

    private LmsAssignmentAccessPolicy policy;
    private LmsCallerPermissions permissions;
    private AttemptLogRepository repository;
    private LmsAttemptLogOperations operations;
    private final UserAccessContext access = new UserAccessContext("user-1", "erg", List.of(), List.of(), null, null);

    @BeforeEach
    void setUp() {
        policy = mock(LmsAssignmentAccessPolicy.class);
        permissions = mock(LmsCallerPermissions.class);
        repository = mock(AttemptLogRepository.class);
        operations = new LmsAttemptLogOperations(policy, permissions, repository);
        Assignment assignment = new Assignment();
        assignment.setId("asg-1");
        assignment.setTenantId("erg");
        assignment.setKind(Assignment.KIND_TRAINING);
        when(policy.assignment("erg", "asg-1")).thenReturn(assignment);
        when(policy.learnerKey("erg", "user-1")).thenReturn("stu-1");
    }

    @Test
    void numbersAttemptsAndCountsTheBestWhileShowingTheLatest() {
        AttemptResponseRows rows = new AttemptResponseRows();
        AttemptLogResponse log = LmsAttemptLogOperations.log("asg-1", "stu-1", "training", List.of(
                rows.row("a1", 0, 60d, 6L), rows.row("a2", 1, 90d, 9L), rows.row("a3", 2, 70d, 7L)));

        assertThat(log.attemptCount()).isEqualTo(3);
        assertThat(log.bestPercent()).isEqualTo(90d);
        assertThat(log.latestPercent()).isEqualTo(70d);
        assertThat(log.attempts()).extracting(e -> e.number()).containsExactly(1, 2, 3);
        assertThat(log.attempts()).extracting(e -> e.best()).containsExactly(false, true, false);
        assertThat(log.attempts()).extracting(e -> e.latest()).containsExactly(false, false, true);
        assertThat(log.attempts().getFirst().durationSeconds()).isEqualTo(600);
        assertThat(log.attempts().getFirst().correctCount()).isEqualTo(6L);
    }

    @Test
    void aTestingRetakeCountsTheLatestHandInEvenWhenItScoresLower() {
        AttemptResponseRows rows = new AttemptResponseRows();
        AttemptLogResponse log = LmsAttemptLogOperations.log("asg-1", "stu-1", "testing",
                List.of(rows.row("a1", 0, 90d, 9L), rows.row("a2", 1, 40d, 4L)));

        assertThat(log.bestPercent()).isEqualTo(40d);
        assertThat(log.attempts()).extracting(e -> e.best()).containsExactly(false, true);
    }

    @Test
    void equalBestScoresCountTheNewerAttempt() {
        AttemptResponseRows rows = new AttemptResponseRows();
        AttemptLogResponse log = LmsAttemptLogOperations.log("asg-1", "stu-1", "training",
                List.of(rows.row("a1", 0, 80d, 8L), rows.row("a2", 1, 80d, 8L)));

        assertThat(log.attempts()).extracting(e -> e.best()).containsExactly(false, true);
    }

    @Test
    void noAttemptsGiveAnEmptyLog() {
        AttemptLogResponse log = LmsAttemptLogOperations.log("asg-1", "stu-1", "testing", List.of());

        assertThat(log.attemptCount()).isZero();
        assertThat(log.bestPercent()).isNull();
        assertThat(log.latestPercent()).isNull();
    }

    @Test
    void learnerReadsTheirOwnLogWithoutATeacherPermission() {
        when(repository.findHandedIn(any(), any(), any(), any(Pageable.class))).thenReturn(List.of());

        AttemptLogResponse log = operations.attemptLog("asg-1", null, access);

        assertThat(log.studentId()).isEqualTo("stu-1");
        verify(repository).findHandedIn(any(), any(), org.mockito.ArgumentMatchers.eq("stu-1"), any(Pageable.class));
        verify(policy, never()).ensureReviewScope(any(), any(), any());
    }

    @Test
    void learnerCannotReadAnotherLearnersLog() {
        when(permissions.hasAny(LmsAttemptLogOperations.TEACHER_READ)).thenReturn(false);

        assertThatThrownBy(() -> operations.attemptLog("asg-1", "stu-2", access)).isInstanceOf(ForbiddenException.class);
        verify(repository, never()).findHandedIn(any(), any(), any(), any(Pageable.class));
    }

    @Test
    void teacherReadIsCheckedAgainstTheClassScope() {
        when(permissions.hasAny(LmsAttemptLogOperations.TEACHER_READ)).thenReturn(true);
        org.mockito.Mockito.doThrow(new ForbiddenException("scope")).when(policy).ensureReviewScope(any(), any(), any());

        assertThatThrownBy(() -> operations.attemptLog("asg-1", "stu-2", access)).isInstanceOf(ForbiddenException.class);
        verify(repository, never()).findHandedIn(any(), any(), any(), any(Pageable.class));
    }

    private static final class AttemptResponseRows {
        AttemptLogProjection row(String id, int hour, Double percent, Long correct) {
            OffsetDateTime started = T0.plusHours(hour);
            OffsetDateTime submitted = started.plusMinutes(10);
            return new AttemptLogProjection(id, started, submitted, submitted, percent / 10, 10d, percent, 10, correct);
        }
    }
}
