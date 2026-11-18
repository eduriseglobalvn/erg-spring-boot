# src/main/java/com/erg/ergspringboot/reporting/internal/ReportJobUseCase.java

- ReportJobUseCase · class · L20-L124 — @Service public class ReportJobUseCase implements ReportJobPort
- ReportJobUseCase · method · L24-L26 — public ReportJobUseCase(ReportJobRepository repository)
- enqueueAssignmentProgress · method · L28-L33 — @Transactional(value = "postgresTransactionManager") public ReportJobResponse enqueueAssignmentProgress( String tenantId, String requestedBy, String assignmentId, String idempotencyKey)
- enqueueAssignmentProgress · method · L35-L73 — @Override @Transactional(value = "postgresTransactionManager") public ReportJobResponse enqueueAssignmentProgress( String tenantId, String requestedBy, String assignmentId, String idempotencyKey, ReportExportOptions options)
- get · method · L75-L80 — @Transactional(value = "postgresTransactionManager", readOnly = true) public ReportJobResponse get(String tenantId, String id)
- requestedBy · method · L82-L86 — @Override @Transactional(value = "postgresTransactionManager", readOnly = true) public java.util.Optional<String> requestedBy(String tenantId, String id)
- toResponse · method · L88-L93 — public ReportJobResponse toResponse(ReportJob job)
- requestJson · method · L95-L108 — private Map<String, Object> requestJson(String assignmentId, String format, ReportExportOptions options)
- sameRequest · method · L110-L119 — private boolean sameRequest(Map<String, Object> existing, Map<String, Object> requested)
- put · method · L121-L123 — private void put(Map<String, Object> target, String key, String value)
