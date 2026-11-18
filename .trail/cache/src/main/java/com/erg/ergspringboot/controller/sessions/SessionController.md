# src/main/java/com/erg/ergspringboot/controller/sessions/SessionController.java

- SessionController · class · L16-L86 — @RestController public class SessionController
- SessionController · method · L21-L23 — public SessionController(SessionService sessionService)
- currentBootstrap · method · L25-L34 — @GetMapping({"/api/v1/sessions/current", "/api/v1/session/current"}) public ApiResponse<SessionBootstrapResponse> currentBootstrap(HttpServletRequest request)
- currentSession · method · L36-L45 — @GetMapping("/api/v1/sessions/context") public ApiResponse<SessionContextResponse> currentSession(HttpServletRequest request)
- sessionId · method · L47-L65 — private String sessionId(HttpServletRequest request)
- tenantId · method · L67-L81 — private String tenantId(HttpServletRequest request)
- requestId · method · L83-L85 — private String requestId(HttpServletRequest request)
