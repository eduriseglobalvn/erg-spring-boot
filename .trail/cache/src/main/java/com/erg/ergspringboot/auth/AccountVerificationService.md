# src/main/java/com/erg/ergspringboot/auth/AccountVerificationService.java

- AccountVerificationService · class · L26-L220 — @Service public class AccountVerificationService
- AccountVerificationService · method · L40-L52 — public AccountVerificationService( UserRepository userRepository, AccountVerificationCodeRepository codeRepository, AccountMailSender mailSender, PasswordService passwordService, UserActivityRepository userActivityRepository )
- requestRecoveryEmailChallenge · method · L54-L59 — @Transactional public RecoveryEmailChallengeResponse requestRecoveryEmailChallenge( String userId, String tenantId, String requestedEmail )
- isGoogleEmail · method · L61-L65 — public static boolean isGoogleEmail(String email)
- requestRecoveryEmailChallenge · method · L67-L117 — @Transactional public RecoveryEmailChallengeResponse requestRecoveryEmailChallenge( String userId, String tenantId, String requestedEmail, UserAuditContext auditContext )
- verifyRecoveryEmail · method · L119-L124 — @Transactional public RecoveryEmailVerificationResponse verifyRecoveryEmail( String userId, String tenantId, String challengeId, String otp )
- verifyRecoveryEmail · method · L126-L159 — @Transactional public RecoveryEmailVerificationResponse verifyRecoveryEmail( String userId, String tenantId, String challengeId, String otp, UserAuditContext auditContext )
- recordActivity · method · L161-L179 — private void recordActivity(User user, UserAuditContext auditContext, String action, Map<String, Object> after)
- lifecycle · method · L181-L194 — private AccountLifecycleResponse lifecycle(User user)
- findUser · method · L196-L199 — private User findUser(String userId, String tenantId)
- normalizeEmail · method · L201-L206 — private String normalizeEmail(String email)
- normalizeTenant · method · L208-L210 — private String normalizeTenant(String tenantId)
- maskEmail · method · L212-L215 — private String maskEmail(String email)
- failure · method · L217-L219 — private AccountLifecycleException failure(HttpStatus status, String code, String message)
