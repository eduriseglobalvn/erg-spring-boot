package com.erg.ergspringboot.lms;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.attempt.LmsAttemptUseCase;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.platform.cache.CacheInvalidationService;
import com.erg.ergspringboot.platform.sync.LmsSyncOperationService;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentResourceRepository;
import com.erg.ergspringboot.lms.internal.core.LmsAssignmentService;
import com.erg.ergspringboot.lms.internal.core.LmsAttemptService;
import com.erg.ergspringboot.lms.internal.core.LmsClassroomService;
import com.erg.ergspringboot.lms.internal.core.LmsQuizService;
import com.erg.ergspringboot.lms.internal.core.LmsStudentService;
import com.erg.ergspringboot.lms.internal.quiz.runtime.AttemptEventRecorder;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizAttemptGradingService;
import com.erg.ergspringboot.lms.internal.quiz.runtime.QuizRuntimePackageService;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.springframework.cache.CacheManager;

/** Mock-backed wiring of the attempt use case with the real access policy, for unit/contract tests. */
public final class LmsAttemptFixture {
    public final LmsClassroomService classrooms = mock(LmsClassroomService.class);
    public final LmsAssignmentService assignments = mock(LmsAssignmentService.class);
    public final LmsQuizService quizzes = mock(LmsQuizService.class);
    public final LmsAttemptService attempts = mock(LmsAttemptService.class);
    public final LmsStudentService students = mock(LmsStudentService.class);
    public final QuizRuntimePackageService packages = mock(QuizRuntimePackageService.class);
    public final QuizAttemptGradingService grading = mock(QuizAttemptGradingService.class);
    public final AttemptEventRecorder events = mock(AttemptEventRecorder.class);
    public final CacheManager caches = mock(CacheManager.class);
    public final AssignmentRecipientRepository recipients = mock(AssignmentRecipientRepository.class);
    public final AssignmentResourceRepository resources = mock(AssignmentResourceRepository.class);
    public final LmsCallerPermissions permissions = mock(LmsCallerPermissions.class);
    /** Retakes a teacher granted to the student under test. */
    public long retakeGrants;
    public final LmsAssignmentAccessPolicy policy = new LmsAssignmentAccessPolicy(
            assignments, classrooms, students, recipients, resources, permissions);

    public LmsAttemptFixture() {
        lenient().when(attempts.save(any(Attempt.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(attempts.saveAndFlush(any(Attempt.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(attempts.findInProgress(any(), any(), any(), any())).thenReturn(Optional.empty());
        lenient().when(attempts.countCompletedForLimit(any(), any(), any(), any())).thenReturn(0L);
        // Same rule as LmsAttemptService.limitReached, over the stubbed count and retakeGrants.
        lenient().when(attempts.limitReached(any(), any(), any(), any(), any())).thenAnswer(invocation -> {
            Integer limit = invocation.getArgument(4);
            if (limit == null || limit <= 0) return false;
            long used = attempts.countCompletedForLimit(invocation.getArgument(0), invocation.getArgument(1),
                    invocation.getArgument(2), invocation.getArgument(3));
            return used >= limit + retakeGrants;
        });
        lenient().when(students.findFirstByTenantIdAndAuthUserId(any(), any())).thenReturn(Optional.empty());
        lenient().when(students.findByTenantIdAndId(any(), any())).thenReturn(Optional.empty());
        lenient().when(resources.findByTenantIdAndAssignmentIdAndQuizId(any(), any(), any())).thenReturn(Optional.empty());
        lenient().when(recipients.findFirstByTenantIdAndAssignmentIdAndStudentId(any(), any(), any())).thenReturn(Optional.empty());
        // The legacy student_ids snapshot is asked in SQL; these fixtures list their learner in it.
        lenient().when(recipients.legacySnapshotNames(any(), any(), any())).thenReturn(true);
        lenient().when(grading.runtimeQuestionIds(any())).thenReturn(Set.of());
        lenient().when(packages.startInfo(any(), any(), any())).thenReturn(QuizStartInfo.of(null, null));
    }

    public LmsAttemptUseCase useCase(Clock clock) {
        return useCase(clock, Duration.ofSeconds(90), null);
    }

    public LmsAttemptUseCase useCase(Clock clock, Duration grace, LmsSyncOperationService sync) {
        return new LmsAttemptUseCase(policy, quizzes, attempts, students, packages, grading, events,
                new LmsReadCacheInvalidator(caches, (CacheInvalidationService) null), null, sync, event -> { }, clock, grace);
    }
}
