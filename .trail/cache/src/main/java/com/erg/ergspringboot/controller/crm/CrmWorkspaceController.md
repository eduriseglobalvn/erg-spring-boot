# src/main/java/com/erg/ergspringboot/controller/crm/CrmWorkspaceController.java

- CrmWorkspaceController · class · L30-L117 — @RestController @RequestMapping("/api/v1/crm") public class CrmWorkspaceController
- CrmWorkspaceController · method · L36-L38 — public CrmWorkspaceController(CrmOperations service)
- workspace · method · L40-L47 — @GetMapping("/workspace") public ApiResponse<WorkspaceResponse> workspace( @RequestParam(required = false, defaultValue = "0") int page, @RequestParam(required = false, defaultValue = "500") int size, HttpServletRequest request )
- updateLeadStatus · method · L49-L54 — @PatchMapping("/leads/{leadId}/status") public ApiResponse<LeadResponse> updateLeadStatus( @PathVariable String leadId, @Valid @RequestBody UpdateLeadStatusRequest body, HttpServletRequest request )
- createOpportunity · method · L56-L64 — @PostMapping("/opportunities") public ApiResponse<OpportunityResponse> createOpportunity( @Valid @RequestBody CreateOpportunityRequest body, @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest request )
- updateOpportunity · method · L66-L73 — @PatchMapping("/opportunities/{opportunityId}") public ApiResponse<OpportunityResponse> updateOpportunity( @PathVariable String opportunityId, @Valid @RequestBody UpdateOpportunityRequest body, HttpServletRequest request )
- createFollowUp · method · L75-L82 — @PostMapping("/follow-ups") public ApiResponse<FollowUpResponse> createFollowUp( @Valid @RequestBody CreateFollowUpRequest body, @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest request )
- updateFollowUpCompletion · method · L84-L91 — @PatchMapping("/follow-ups/{followUpId}/completion") public ApiResponse<FollowUpResponse> updateFollowUpCompletion( @PathVariable String followUpId, @Valid @RequestBody UpdateFollowUpCompletionRequest body, HttpServletRequest request )
- createHandover · method · L93-L100 — @PostMapping("/handovers") public ApiResponse<HandoverResponse> createHandover( @Valid @RequestBody CreateHandoverRequest body, @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest request )
- approveHandover · method · L102-L108 — @PostMapping("/handovers/{handoverId}/approve") public ApiResponse<HandoverResponse> approveHandover( @PathVariable String handoverId, @Valid @RequestBody ApproveHandoverRequest body, HttpServletRequest request )
- ok · method · L110-L112 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L114-L116 — private String requestId(HttpServletRequest request)
