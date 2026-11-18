# src/main/java/com/erg/ergspringboot/auth/AuthOperations.java

- AuthOperations · class · L21-L80 — @Service public class AuthOperations
- AuthOperations · method · L29-L40 — public AuthOperations( AuthLoginUseCase loginFlow, AuthRefreshUseCase refreshFlow, AuthSessionLifecycleUseCase sessionLifecycle, AuthSecurityQueryUseCase securityQueries, AccountVerificationService verification)
- requestRecoveryEmailChallenge · method · L42-L45 — public RecoveryEmailChallengeResponse requestRecoveryEmailChallenge( String userId, String tenantId, RecoveryEmailChallengeRequest request, AuthAuditContext audit)
- verifyRecoveryEmail · method · L47-L50 — public RecoveryEmailVerificationResponse verifyRecoveryEmail( String userId, String tenantId, String challengeId, String otp, AuthAuditContext audit)
- requireVerification · method · L52-L55 — private AccountVerificationService requireVerification()
- login · method · L57-L59 — public AuthResponse login(LoginRequest request, AuthClientContext context)
- refresh · method · L61-L63 — public TokenResponse refresh(RefreshRequest request, AuthClientContext context)
- logout · method · L65-L67 — public void logout(String userId, String tenantId, String sessionId)
- logoutAll · method · L69-L71 — public int logoutAll(String userId, String tenantId)
- loginAttempts · method · L73-L75 — public List<LoginAttemptResponse> loginAttempts(String userId, String email)
- ipSecurityStatus · method · L77-L79 — public IpSecurityStatusResponse ipSecurityStatus(String email, AuthClientContext context)
