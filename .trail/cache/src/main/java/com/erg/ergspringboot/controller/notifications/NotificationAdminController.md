# src/main/java/com/erg/ergspringboot/controller/notifications/NotificationAdminController.java

- NotificationAdminController · class · L21-L82 — @RestController @RequestMapping("/api/v1/admin/notifications") public class NotificationAdminController
- NotificationAdminController · method · L28-L34 — public NotificationAdminController( NotificationAdminOperations operations, NotificationSecuritySupport security )
- send · method · L36-L44 — @PostMapping({"/send", "/broadcast"}) public ApiResponse<AdminSendResponse> send(@Valid @RequestBody AdminSendRequest body, HttpServletRequest request)
- stats · method · L46-L54 — @GetMapping("/stats") public ApiResponse<AdminStatsResponse> stats(HttpServletRequest request)
- runOutbox · method · L56-L60 — @PostMapping("/outbox/run") public ApiResponse<OutboxRunResponse> runOutbox(HttpServletRequest request)
- replayDeadLetters · method · L62-L73 — @PostMapping("/outbox/replay-dead") public ApiResponse<DeadLetterReplayResponse> replayDeadLetters( @RequestParam(name = "limit", defaultValue = "100") int limit, HttpServletRequest request )
- ok · method · L75-L77 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L79-L81 — private String requestId(HttpServletRequest request)
