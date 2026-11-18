# src/main/java/com/erg/ergspringboot/controller/notifications/NotificationDeviceController.java

- NotificationDeviceController · class · L22-L93 — @RestController @RequestMapping("/api/v1/notification-devices") public class NotificationDeviceController
- NotificationDeviceController · method · L29-L33 — @org.springframework.beans.factory.annotation.Autowired public NotificationDeviceController(NotificationOperations notifications, NotificationSecuritySupport security)
- register · method · L35-L47 — @PostMapping public ApiResponse<DeviceRegistrationResponse> register( @Valid @RequestBody RegisterDeviceRequest body, HttpServletRequest request )
- unregister · method · L49-L58 — @PostMapping("/unregister") public ApiResponse<Map<String, Boolean>> unregister( @RequestBody UnregisterDeviceRequest body, HttpServletRequest request )
- heartbeat · method · L60-L72 — @PostMapping("/heartbeat") public ApiResponse<DeviceRegistrationResponse> heartbeat( @RequestBody HeartbeatDeviceRequest body, HttpServletRequest request )
- revoke · method · L74-L84 — @DeleteMapping("/{deviceId}") public ApiResponse<Map<String, Boolean>> revoke( @PathVariable String deviceId, @RequestParam(required = false) String portal, HttpServletRequest request )
- ok · method · L86-L88 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L90-L92 — private String requestId(HttpServletRequest request)
