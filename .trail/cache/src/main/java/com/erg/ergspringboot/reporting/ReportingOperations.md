# src/main/java/com/erg/ergspringboot/reporting/ReportingOperations.java

- ReportingOperations · class · L10-L76 — @Service public class ReportingOperations
- ReportingOperations · method · L16-L22 — @Autowired public ReportingOperations(ReportJobPort jobs, AssignmentScopeLookup assignments, ReportingAnalyticsPort analytics)
- ReportingOperations · method · L24-L26 — public ReportingOperations(ReportJobPort jobs, AssignmentScopeLookup assignments)
- enqueueAssignmentProgress · method · L28-L32 — public ReportJobResponse enqueueAssignmentProgress( UserAccessContext access, String assignmentId, String idempotencyKey )
- enqueueAssignmentProgress · method · L34-L49 — public ReportJobResponse enqueueAssignmentProgress( UserAccessContext access, String assignmentId, String idempotencyKey, ReportExportOptions options )
- status · method · L55-L69 — public ReportJobResponse status(UserAccessContext access, String jobId)
- assignmentProgress · method · L71-L75 — public ReportingResponses.AssignmentProgressReportResponse assignmentProgress( UserAccessContext access, String assignmentId, AssignmentProgressFilter filter)
