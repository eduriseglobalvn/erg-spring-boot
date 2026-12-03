package com.erg.ergspringboot.lms;

import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AttemptLogRepository;
import com.erg.ergspringboot.lms.persistence.projection.AttemptLogProjection;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every handed-in attempt of one student on one assignment (owner rule 02/12/2026: training counts the best of many). */
@Service
@Transactional(value = "postgresTransactionManager", readOnly = true)
public class LmsAttemptLogOperations {

    /** Teacher-side read permissions, matching the class score board. */
    static final String[] TEACHER_READ = {"lms.grade.read", "lms.assignment.progress.read", "lms.manage", "*"};
    // shortcut: one page of attempts; a training assignment redone more than this many times shows the first 500, page it then.
    static final int MAX_ATTEMPTS = 500;

    private final LmsAssignmentAccessPolicy policy;
    private final LmsCallerPermissions permissions;
    private final AttemptLogRepository attempts;

    public LmsAttemptLogOperations(LmsAssignmentAccessPolicy policy, LmsCallerPermissions permissions, AttemptLogRepository attempts) {
        this.policy = policy;
        this.permissions = permissions;
        this.attempts = attempts;
    }

    public record AttemptLogEntry(String attemptId, int number, OffsetDateTime submittedAt, Integer durationSeconds,
            Long correctCount, Integer totalQuestions, Double score, Double maxScore, Double percent, boolean best, boolean latest) { }

    public record AttemptLogResponse(String assignmentId, String studentId, String kind, int attemptCount,
            Double bestPercent, Double latestPercent, List<AttemptLogEntry> attempts) { }

    /** {@code studentId} null or the caller's own key reads the caller's attempts; anyone else needs a teacher permission and class scope. */
    public AttemptLogResponse attemptLog(String assignmentId, String studentId, UserAccessContext access) {
        Assignment assignment = policy.assignment(access.tenantId(), assignmentId);
        String self = policy.learnerKey(access.tenantId(), access.userId());
        String target = studentId == null || studentId.isBlank() || studentId.equals(access.userId()) ? self : studentId.trim();
        if (!target.equals(self)) {
            if (!permissions.hasAny(TEACHER_READ)) throw new ForbiddenException("You can only access your own attempts");
            policy.ensureReviewScope(assignment, target, access);
        }
        List<AttemptLogProjection> rows = attempts.findHandedIn(assignment.getTenantId(), assignmentId, target,
                PageRequest.of(0, MAX_ATTEMPTS));
        return log(assignmentId, target, Assignment.kindOf(assignment.getKind()), rows);
    }

    /** Numbers attempts in start order and flags the one that counts (same rule as the score summaries) and the latest. */
    static AttemptLogResponse log(String assignmentId, String studentId, String kind, List<AttemptLogProjection> rows) {
        int best = -1;
        int latest = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (best < 0 || beats(rows.get(i), rows.get(best))) best = i;
            if (latest < 0 || newer(rows.get(i), rows.get(latest))) latest = i;
        }
        // Testing counts the latest hand-in (a granted retake replaces the earlier score), as BestHandedInAttempt does.
        if (Assignment.KIND_TESTING.equals(kind)) best = latest;
        List<AttemptLogEntry> entries = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            AttemptLogProjection row = rows.get(i);
            entries.add(new AttemptLogEntry(row.id(), i + 1, row.submittedAt(), seconds(row), row.correctCount(),
                    row.totalQuestions(), row.score(), row.maxScore(), row.percent(), i == best, i == latest));
        }
        return new AttemptLogResponse(assignmentId, studentId, kind, rows.size(),
                best < 0 ? null : rows.get(best).percent(), latest < 0 ? null : rows.get(latest).percent(), entries);
    }

    private static boolean beats(AttemptLogProjection a, AttemptLogProjection b) {
        double pa = a.percent() == null ? -1 : a.percent();
        double pb = b.percent() == null ? -1 : b.percent();
        return pa != pb ? pa > pb : newer(a, b);
    }

    private static boolean newer(AttemptLogProjection a, AttemptLogProjection b) {
        OffsetDateTime ta = a.updatedAt() != null ? a.updatedAt() : a.submittedAt();
        OffsetDateTime tb = b.updatedAt() != null ? b.updatedAt() : b.submittedAt();
        if (ta != null && tb != null && !ta.isEqual(tb)) return ta.isAfter(tb);
        if (ta != null && tb == null) return true;
        if (ta == null && tb != null) return false;
        return a.id().compareTo(b.id()) > 0;
    }

    private static Integer seconds(AttemptLogProjection row) {
        if (row.startedAt() == null || row.submittedAt() == null || row.submittedAt().isBefore(row.startedAt())) return null;
        return (int) Math.min(Integer.MAX_VALUE, Duration.between(row.startedAt(), row.submittedAt()).getSeconds());
    }
}
