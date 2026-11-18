# src/main/java/com/erg/ergspringboot/reporting/ReportJobPort.java

- ReportJobPort · interface · L6-L24 — public interface ReportJobPort
- enqueueAssignmentProgress · method · L9-L10 — ReportJobResponse enqueueAssignmentProgress( String tenantId, String requestedBy, String assignmentId, String idempotencyKey);
- enqueueAssignmentProgress · method · L12-L16 — default ReportJobResponse enqueueAssignmentProgress( String tenantId, String requestedBy, String assignmentId, String idempotencyKey, ReportExportOptions options)
- get · method · L18-L18 — ReportJobResponse get(String tenantId, String id);
- requestedBy · method · L21-L23 — default java.util.Optional<String> requestedBy(String tenantId, String id)
