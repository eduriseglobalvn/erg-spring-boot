# src/main/java/com/erg/ergspringboot/lms/LmsAttemptQueryPort.java

- LmsAttemptQueryPort · interface · L13-L19 — public interface LmsAttemptQueryPort
- summarizeAssignmentProgress · method · L14-L14 — AssignmentProgressProjection summarizeAssignmentProgress(String tenantId, String assignmentId);
- findAssignmentAttemptSummaries · method · L15-L15 — Page<AttemptSummaryProjection> findAssignmentAttemptSummaries(String tenantId, String assignmentId, String status, Pageable pageable);
- findLatestAttemptScoresForRecipients · method · L16-L16 — List<AttemptScoreProjection> findLatestAttemptScoresForRecipients(String tenantId, String assignmentId, Collection<String> studentIds);
- findBestAttemptScoresForRecipients · method · L17-L17 — List<AttemptScoreProjection> findBestAttemptScoresForRecipients(String tenantId, String assignmentId, Collection<String> studentIds);
- findTeacherPendingReviews · method · L18-L18 — Page<PendingReviewProjection> findTeacherPendingReviews(String tenantId, String teacherId, Pageable pageable);
