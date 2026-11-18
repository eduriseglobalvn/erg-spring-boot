# src/main/java/com/erg/ergspringboot/lms/internal/readmodel/JpaLmsAttemptQueryAdapter.java

- JpaLmsAttemptQueryAdapter · class · L16-L29 — @Service public class JpaLmsAttemptQueryAdapter implements LmsAttemptQueryPort
- JpaLmsAttemptQueryAdapter · method · L20-L22 — public JpaLmsAttemptQueryAdapter(AttemptRepository attempts)
- summarizeAssignmentProgress · method · L24-L24 — @Override public AssignmentProgressProjection summarizeAssignmentProgress(String tenantId, String assignmentId)
- findAssignmentAttemptSummaries · method · L25-L25 — @Override public Page<AttemptSummaryProjection> findAssignmentAttemptSummaries(String tenantId, String assignmentId, String status, Pageable pageable)
- findLatestAttemptScoresForRecipients · method · L26-L26 — @Override public List<AttemptScoreProjection> findLatestAttemptScoresForRecipients(String tenantId, String assignmentId, Collection<String> studentIds)
- findBestAttemptScoresForRecipients · method · L27-L27 — @Override public List<AttemptScoreProjection> findBestAttemptScoresForRecipients(String tenantId, String assignmentId, Collection<String> studentIds)
- findTeacherPendingReviews · method · L28-L28 — @Override public Page<PendingReviewProjection> findTeacherPendingReviews(String tenantId, String teacherId, Pageable pageable)
