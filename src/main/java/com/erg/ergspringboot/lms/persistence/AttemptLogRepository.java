package com.erg.ergspringboot.lms.persistence;

import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.projection.AttemptLogProjection;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** A student's handed-in attempts on one assignment, kept out of {@link AttemptRepository} to hold its size ceiling. */
public interface AttemptLogRepository extends Repository<Attempt, String> {

    @Query("""
            select new com.erg.ergspringboot.lms.persistence.projection.AttemptLogProjection(
                attempt.id, attempt.startedAt, attempt.submittedAt, attempt.updatedAt, attempt.score, attempt.maxScore,
                attempt.percent, attempt.totalQuestions,
                (select sum(case when ans.correct = true then 1L else 0L end)
                    from AttemptAnswerRow ans where ans.tenantId = attempt.tenantId and ans.attemptId = attempt.id)
            )
            from Attempt attempt
            where attempt.tenantId = :tenantId
              and attempt.assignmentId = :assignmentId
              and attempt.studentId = :studentId
              and lower(attempt.status) in :completedStates
            order by attempt.startedAt asc, attempt.id asc
            """)
    List<AttemptLogProjection> findHandedIn(String tenantId, String assignmentId, String studentId,
            Collection<String> completedStates, Pageable pageable);

    /** Uses the attempt state vocabulary owned by {@code LmsStatePolicy}. */
    default List<AttemptLogProjection> findHandedIn(String tenantId, String assignmentId, String studentId, Pageable pageable) {
        return findHandedIn(tenantId, assignmentId, studentId, LmsStatePolicy.completedAttemptStates(), pageable);
    }
}
