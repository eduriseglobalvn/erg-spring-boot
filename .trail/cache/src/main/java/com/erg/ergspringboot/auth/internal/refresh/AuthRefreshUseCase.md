# src/main/java/com/erg/ergspringboot/auth/internal/refresh/AuthRefreshUseCase.java

- AuthRefreshUseCase · class · L26-L173 — @Service public class AuthRefreshUseCase
- AuthRefreshUseCase · method · L38-L48 — @Autowired public AuthRefreshUseCase( AuthSessionRepository sessions, AuthTokenService tokens, UserRepository users, ObjectProvider<SecurityEventRepository> securityEvents, ObjectProvider<RefreshTokenHistoryRepository> refreshHistory)
- AuthRefreshUseCase · method · L51-L55 — public AuthRefreshUseCase(AuthSessionRepository sessions, AuthTokenService tokens, UserRepository users)
- setSecurityEventRepository · method · L57-L59 — public void setSecurityEventRepository(SecurityEventRepository securityEvents)
- setRefreshTokenHistoryRepository · method · L61-L63 — public void setRefreshTokenHistoryRepository(RefreshTokenHistoryRepository refreshHistory)
- refresh · method · L69-L115 — @Transactional(noRollbackFor = AuthFailure.InvalidToken.class) public TokenResponse refresh(RefreshRequest request, AuthClientContext context)
- handleReplay · method · L117-L144 — private void handleReplay(AuthSession replayed, AuthClientContext context)
- activeAccountSessions · method · L146-L152 — private List<AuthSession> activeAccountSessions(String userId, String tenantId)
- isSessionActive · method · L154-L158 — private boolean isSessionActive(AuthSession session)
- isUserActive · method · L160-L164 — private boolean isUserActive(AuthSession session)
- firstNonBlank · method · L166-L168 — private String firstNonBlank(String value, String fallback)
- now · method · L170-L172 — private OffsetDateTime now()
