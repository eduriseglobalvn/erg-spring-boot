# src/main/java/com/erg/ergspringboot/auth/internal/session/AuthSessionLifecycleUseCase.java

- AuthSessionLifecycleUseCase · class · L13-L73 — @Service public class AuthSessionLifecycleUseCase
- AuthSessionLifecycleUseCase · method · L20-L22 — public AuthSessionLifecycleUseCase(AuthSessionRepository sessions)
- logout · method · L24-L31 — @Transactional public void logout(String userId, String tenantId, String sessionId)
- logoutAll · method · L33-L39 — @Transactional public int logoutAll(String userId, String tenantId)
- activeAccountSessions · method · L41-L47 — private List<AuthSession> activeAccountSessions(String userId, String tenantId)
- revokeSessions · method · L49-L58 — private void revokeSessions(List<AuthSession> activeSessions, OffsetDateTime revokedAt, String reason)
- isSessionActive · method · L60-L64 — private boolean isSessionActive(AuthSession session)
- firstNonBlank · method · L66-L68 — private String firstNonBlank(String value, String fallback)
- now · method · L70-L72 — private OffsetDateTime now()
