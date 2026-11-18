# src/main/java/com/erg/ergspringboot/controller/lms/LmsAssignmentController.java

- LmsAssignmentController · class · L34-L125 — @RestController public class LmsAssignmentController
- LmsAssignmentController · method · L39-L41 — public LmsAssignmentController(LmsOperations operations)
- create · method · L43-L53 — @PostMapping("/api/v1/lms/assignments") @LmsAssignmentCreate public ApiResponse<CreateAssignmentResponse> create( @RequestBody CreateAssignmentRequest body, @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest request )
- update · method · L55-L65 — @PatchMapping("/api/v1/lms/assignments/{assignmentId}") @LmsAssignmentUpdate public ApiResponse<Void> update( @PathVariable String assignmentId, @RequestBody UpdateAssignmentRequest body, HttpServletRequest request )
- updateRecipients · method · L67-L77 — @PutMapping("/api/v1/lms/assignments/{assignmentId}/recipients") @LmsAssignmentAssign public ApiResponse<CreateAssignmentResponse> updateRecipients( @PathVariable String assignmentId, @RequestBody UpdateRecipientsRequest body, HttpServletRequest request )
- delete · method · L79-L85 — @DeleteMapping("/api/v1/lms/assignments/{assignmentId}") @LmsAssignmentDelete public ApiResponse<Void> delete(@PathVariable String assignmentId, HttpServletRequest request)
- createGroup · method · L87-L96 — @PostMapping("/api/v1/lms/student-groups") @LmsStudentGroupCreate public ApiResponse<StudentGroupResponse> createGroup( @RequestBody StudentGroupRequest body, HttpServletRequest request )
- updateGroup · method · L98-L108 — @PutMapping("/api/v1/lms/student-groups/{groupId}") @LmsStudentGroupUpdate public ApiResponse<StudentGroupResponse> updateGroup( @PathVariable String groupId, @RequestBody StudentGroupRequest body, HttpServletRequest request )
- deleteGroup · method · L110-L116 — @DeleteMapping("/api/v1/lms/student-groups/{groupId}") @LmsStudentGroupDelete public ApiResponse<Void> deleteGroup(@PathVariable String groupId, HttpServletRequest request)
- ok · method · L118-L120 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L122-L124 — private String requestId(HttpServletRequest request)
