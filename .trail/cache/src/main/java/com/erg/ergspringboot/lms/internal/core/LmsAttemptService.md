# src/main/java/com/erg/ergspringboot/lms/internal/core/LmsAttemptService.java

- LmsAttemptService · class · L14-L115 — @Service @Transactional(value = "postgresTransactionManager", readOnly = true) public class LmsAttemptService
- LmsAttemptService · method · L20-L22 — public LmsAttemptService(AttemptRepository repository)
- findByTenantIdAndId · method · L24-L26 — public Optional<Attempt> findByTenantIdAndId(String tenantId, String id)
- findInProgress · method · L28-L31 — public Optional<Attempt> findInProgress(String tenantId, String assignmentId, String quizId, String studentId)
- findByStartIdempotencyKey · method · L33-L45 — public Optional<Attempt> findByStartIdempotencyKey( String tenantId, String assignmentId, String quizId, String studentId, String startIdempotencyKey )
- findTop3ByAssignmentAndStudent · method · L47-L49 — public List<Attempt> findTop3ByAssignmentAndStudent(String tenantId, String assignmentId, String studentId)
- findTop3ByAssignmentsAndStudent · method · L51-L65 — public List<Attempt> findTop3ByAssignmentsAndStudent( String tenantId, Collection<String> assignmentIds, String studentId )
- countCompletedForLimit · method · L67-L74 — public long countCompletedForLimit(String tenantId, String assignmentId, String quizId, String studentId)
- findByAssignment · method · L76-L78 — public List<Attempt> findByAssignment(String tenantId, String assignmentId)
- summarizeAssignmentProgress · method · L80-L83 — public com.erg.ergspringboot.lms.persistence.projection.AssignmentProgressProjection summarizeAssignmentProgress( String tenantId, String assignmentId)
- findByQuiz · method · L85-L87 — public List<Attempt> findByQuiz(String tenantId, String quizId)
- findQuizAttemptSummaries · method · L91-L95 — public List<com.erg.ergspringboot.lms.persistence.projection.AttemptSummaryProjection> findQuizAttemptSummaries( String tenantId, String quizId)
- findScopedQuizAttemptSummaries · method · L97-L103 — public org.springframework.data.domain.Page<com.erg.ergspringboot.lms.persistence.projection.AttemptSummaryProjection> findScopedQuizAttemptSummaries(String tenantId, String quizId, boolean allClasses, java.util.Collection<String> classIds, boolean allUnits, java.util.Collection<String> unitIds, org.springframework.data.domain.Pageable pageable)
- save · method · L105-L108 — @Transactional("postgresTransactionManager") public Attempt save(Attempt attempt)
- saveAndFlush · method · L111-L114 — @Transactional("postgresTransactionManager") public Attempt saveAndFlush(Attempt attempt)
