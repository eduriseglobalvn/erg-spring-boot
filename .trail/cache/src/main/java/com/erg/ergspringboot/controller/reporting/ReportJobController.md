# src/main/java/com/erg/ergspringboot/controller/reporting/ReportJobController.java

- ReportJobController · class · L34-L150 — @RestController @RequestMapping("/api/v1/reports/jobs") public class ReportJobController
- ReportJobController · method · L39-L41 — public ReportJobController(ReportingOperations reporting)
- enqueue · method · L43-L58 — @PostMapping("/assignment-progress") @ReportingRead public ApiResponse<ReportJobResponse> enqueue( @Valid @RequestBody AssignmentProgressJobRequest body, @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyHeader, HttpServletRequest request )
- status · method · L60-L65 — @GetMapping("/{jobId}") @ReportingRead public ApiResponse<ReportJobResponse> status(@PathVariable String jobId, HttpServletRequest request)
- assignmentProgress · method · L67-L84 — @GetMapping("/assignments/{assignmentId}/progress") @ReportingRead public ApiResponse<AssignmentProgressReportResponse> assignmentProgress( @PathVariable String assignmentId, @RequestParam(required = false) String classId, @RequestParam(required = false) String status, @RequestParam(required = false) OffsetDateTime submittedFrom, @RequestParam(required = false) OffsetDateTime submittedTo, @RequestParam(required = false) String timezone, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size, HttpServletRequest request )
- download · method · L86-L105 — @GetMapping("/{jobId}/download") @ReportingRead public ResponseEntity<?> download(@PathVariable String jobId, HttpServletRequest request)
- AssignmentProgressJobRequest · struct · L107-L120 — public record AssignmentProgressJobRequest( @NotBlank String assignmentId, String idempotencyKey, String format, String classId, String status, OffsetDateTime submittedFrom, OffsetDateTime submittedTo, String timezone )
- AssignmentProgressJobRequest · method · L117-L119 — public AssignmentProgressJobRequest(@NotBlank String assignmentId, String idempotencyKey)
- filter · method · L122-L134 — private AssignmentProgressFilter filter(String classId, String status, OffsetDateTime submittedFrom, OffsetDateTime submittedTo, String timezone, int page, int size)
- parseZone · method · L136-L139 — private ZoneId parseZone(String value)
- blank · method · L141-L141 — private String blank(String value)
- ok · method · L143-L145 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L147-L149 — private String requestId(HttpServletRequest request)
