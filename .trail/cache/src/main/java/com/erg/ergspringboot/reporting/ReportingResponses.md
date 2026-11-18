# src/main/java/com/erg/ergspringboot/reporting/ReportingResponses.java

- ReportingResponses · class · L8-L35 — public final class ReportingResponses
- ReportingResponses · method · L9-L9 — private ReportingResponses()
- KpiDefinition · struct · L11-L16 — public record KpiDefinition( String key, String label, String definition, String sourceModel )
- ReportFilter · struct · L18-L26 — public record ReportFilter( String classId, String status, OffsetDateTime submittedFrom, OffsetDateTime submittedTo, String timezone, int page, int size )
- AssignmentProgressReportResponse · struct · L28-L34 — public record AssignmentProgressReportResponse( AssignmentReportResponse report, ReportFilter filter, OffsetDateTime generatedAt, String sourceModel, List<KpiDefinition> kpis )
