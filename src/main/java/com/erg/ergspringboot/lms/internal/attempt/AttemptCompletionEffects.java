package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.lms.LmsAttemptGraded;
import com.erg.ergspringboot.lms.LmsAttemptSubmitted;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.internal.quiz.runtime.AttemptEventRecorder;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;

/** Side effects of a stored attempt: audit event, progress projection, scoped read-cache eviction, domain event. */
final class AttemptCompletionEffects {

    private final AttemptEventRecorder events;
    private final AttemptProgressProjector progress;
    private final LmsReadCacheInvalidator caches;
    private final ApplicationEventPublisher publisher;
    private StudentEnrollmentRepository enrollments;

    AttemptCompletionEffects(AttemptEventRecorder events, AttemptProgressProjector progress,
            LmsReadCacheInvalidator caches, ApplicationEventPublisher publisher) {
        this.events = events;
        this.progress = progress;
        this.caches = caches;
        this.publisher = publisher;
    }

    void setEnrollments(StudentEnrollmentRepository enrollments) {
        this.enrollments = enrollments;
    }

    void submitted(Attempt saved, Assignment assignment, String tenant, LmsAttemptUseCase.Score score,
            OffsetDateTime submitted, boolean late) {
        submitted(saved, assignment, tenant, score, submitted, late, null);
    }

    void submitted(Attempt saved, Assignment assignment, String tenant, LmsAttemptUseCase.Score score,
            OffsetDateTime submitted, boolean late, String callerUserId) {
        events.record(null, saved.getTenantId(), saved.getId(), saved.getQuizId(), saved.getPackageId(), "attempt_submitted",
                null, null, Map.of("score", score.score(), "percent", score.percent(), "passed", score.passed(), "late", late),
                submitted);
        // Self-practice stays out of student_progress: reports and homework progress are about assigned work.
        evictScores(tenant, saved, assignment, saved.getAssignmentId() == null ? progress.studentUserId(saved, tenant)
                : progress.project(saved, assignment, tenant, callerUserId));
        publisher.publishEvent(new LmsAttemptSubmitted("attempt-submitted:" + saved.getId(), tenant, saved.getId(),
                saved.getAssignmentId(), saved.getStudentId(), saved.getStatus(), score.score(), score.max(), score.passed(),
                submitted, late));
    }

    /** The last manual grade made the attempt final (the student rank waits for it). */
    void graded(Attempt saved, String tenant) {
        publisher.publishEvent(new LmsAttemptGraded("attempt-graded:" + saved.getId(), tenant, saved.getId(), saved.getAssignmentId(),
                saved.getStudentId(), saved.getSubmittedAt()));
    }

    void evictReads(String tenant, Attempt attempt, Assignment assignment) {
        evictScores(tenant, attempt, assignment, progress.studentUserId(attempt, tenant));
    }

    /**
     * Scopes the student dashboard eviction to the learner's login user id. Looking the learner up by login id with
     * the attempt's Student.id found nobody, so every start and submit cleared all dashboards of the tenant.
     */
    void evictReads(String tenant, Attempt attempt, Assignment assignment, String studentUserId) {
        // A start or resume moves no score: the class the attempt counts for is enough.
        caches.evictAttemptAfterCommit(tenant, attempt, assignment, studentUserId,
                attempt.getClassId() == null ? List.of() : List.of(attempt.getClassId()));
    }

    /** Homework of a group or of picked students scores in every class the learner is in; class homework needs no lookup. */
    private void evictScores(String tenant, Attempt attempt, Assignment assignment, String studentUserId) {
        boolean acrossClasses = attempt.getAssignmentId() != null && assignment != null && assignment.getRecipientMode() != null
                && !"class".equalsIgnoreCase(assignment.getRecipientMode().trim());
        caches.evictAttemptAfterCommit(tenant, attempt, assignment, studentUserId, acrossClasses && enrollments != null
                ? enrollments.findCurrentClassIds(tenant, attempt.getStudentId()) : List.of());
    }
}
