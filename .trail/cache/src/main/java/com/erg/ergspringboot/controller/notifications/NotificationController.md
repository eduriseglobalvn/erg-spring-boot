# src/main/java/com/erg/ergspringboot/controller/notifications/NotificationController.java

- NotificationController · class · L27-L169 — @RestController @RequestMapping("/api/v1/notifications") public class NotificationController
- NotificationController · method · L34-L38 — @org.springframework.beans.factory.annotation.Autowired public NotificationController(NotificationOperations notifications, NotificationSecuritySupport security)
- list · method · L40-L59 — @GetMapping public ApiResponse<PageResponse<NotificationItemResponse>> list( @RequestParam(required = false) String portal, @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, HttpServletRequest request )
- unreadCount · method · L61-L73 — @GetMapping("/unread-count") public ApiResponse<UnreadCountResponse> unreadCount( @RequestParam(required = false) String portal, HttpServletRequest request )
- get · method · L75-L88 — @GetMapping("/{id}") public ApiResponse<NotificationItemResponse> get( @PathVariable String id, @RequestParam(required = false) String portal, HttpServletRequest request )
- readAll · method · L90-L102 — @PatchMapping("/read-all") public ApiResponse<MarkReadResponse> readAll( @RequestParam(required = false) String portal, HttpServletRequest request )
- markRead · method · L104-L117 — @PatchMapping("/{id}/read") public ApiResponse<MarkReadResponse> markRead( @PathVariable String id, @RequestParam(required = false) String portal, HttpServletRequest request )
- archive · method · L119-L132 — @DeleteMapping("/{id}") public ApiResponse<ArchiveResponse> archive( @PathVariable String id, @RequestParam(required = false) String portal, HttpServletRequest request )
- preferences · method · L134-L146 — @GetMapping("/preferences") public ApiResponse<List<NotificationPreferenceResponse>> preferences( @RequestParam(required = false) String portal, HttpServletRequest request )
- updatePreferences · method · L148-L160 — @PutMapping("/preferences") public ApiResponse<List<NotificationPreferenceResponse>> updatePreferences( @Valid @RequestBody UpdatePreferencesRequest body, HttpServletRequest request )
- ok · method · L162-L164 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L166-L168 — private String requestId(HttpServletRequest request)
