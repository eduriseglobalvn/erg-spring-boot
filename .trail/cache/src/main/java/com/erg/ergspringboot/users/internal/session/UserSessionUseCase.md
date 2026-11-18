# src/main/java/com/erg/ergspringboot/users/internal/session/UserSessionUseCase.java

- UserSessionUseCase · class · L22-L74 — @Service public class UserSessionUseCase
- UserSessionUseCase · method · L28-L31 — public UserSessionUseCase(AuthSessionRepository sessions, UserActivityRepository activities)
- list · method · L33-L38 — @Transactional(readOnly = true) public SessionListResponse list(String userId, String tenantId, String currentSessionId)
- revoke · method · L40-L59 — @Transactional public RevokeSessionResponse revoke(String userId, String tenantId, String sessionId, UserAuditContext audit)
- toResponse · method · L61-L67 — private SessionResponse toResponse(AuthSession session, String currentId)
- deviceType · method · L68-L70 — private String deviceType(String ua)
- tenant · method · L71-L71 — private String tenant(String value)
- iso · method · L72-L72 — private String iso(OffsetDateTime value)
- blank · method · L73-L73 — private boolean blank(String value)
