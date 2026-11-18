# src/main/java/com/erg/ergspringboot/controller/audit/AuditController.java

- AuditController · class · L32-L182 — @RestController @RequestMapping("/api/v1/audit") public class AuditController
- AuditController · method · L38-L41 — public AuditController(AuditOperations audit, ObjectMapper objectMapper)
- events · method · L43-L59 — @GetMapping("/events") @AuditRead public ApiResponse<AuditPage> events( @RequestParam(required = false) OffsetDateTime from, @RequestParam(required = false) OffsetDateTime to, @RequestParam(required = false) String actorId, @RequestParam(required = false) String resourceType, @RequestParam(required = false) String resourceId, @RequestParam(required = false) String outcome, @RequestParam(required = false, defaultValue = "0") int page, @RequestParam(required = false, defaultValue = "100") int size, HttpServletRequest request )
- legalHold · method · L61-L74 — @PutMapping("/events/{eventId}/legal-hold") @AuditManage public ApiResponse<Void> legalHold( @PathVariable String eventId, @RequestBody LegalHoldRequest body, HttpServletRequest request )
- LegalHoldRequest · struct · L76-L77 — public record LegalHoldRequest(Boolean legalHold)
- export · method · L79-L107 — @GetMapping("/export") @AuditExport public ResponseEntity<?> export( @RequestParam(required = false, defaultValue = "json") String format, @RequestParam(required = false) OffsetDateTime from, @RequestParam(required = false) OffsetDateTime to, @RequestParam(required = false) String actorId, @RequestParam(required = false) String resourceType, @RequestParam(required = false) String resourceId, @RequestParam(required = false) String outcome, @RequestParam(required = false, defaultValue = "0") int page, @RequestParam(required = false, defaultValue = "100") int size, HttpServletRequest request )
- query · method · L109-L132 — private AuditQuery query( OffsetDateTime from, OffsetDateTime to, String actorId, String resourceType, String resourceId, String outcome, int page, int size )
- csv · method · L134-L156 — private byte[] csv(AuditPage page)
- details · method · L158-L164 — private String details(Object details)
- cell · method · L166-L169 — private String cell(Object value)
- normalizeFormat · method · L171-L177 — private String normalizeFormat(String format)
- requestId · method · L179-L181 — private String requestId(HttpServletRequest request)
