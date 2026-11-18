# src/main/java/com/erg/ergspringboot/auth/internal/login/LoginAttemptRecorder.java

- LoginAttemptRecorder · class · L22-L92 — final class LoginAttemptRecorder
- LoginAttemptRecorder · method · L32-L39 — LoginAttemptRecorder( AuthLoginAttemptRepository attempts, Optional<MeterRegistry> meterRegistry, LoginFailureEnforcementService failureEnforcement)
- setLoginFailureEnforcementService · method · L41-L43 — void setLoginFailureEnforcementService(LoginFailureEnforcementService failureEnforcement)
- recordLoginAttempt · method · L45-L72 — void recordLoginAttempt( String userId, String email, AuthClientContext context, String portal, String result, String reason)
- recordFailure · method · L74-L83 — void recordFailure( User user, String email, AuthClientContext context, String portal, String reason, boolean enforceThreshold)
- normalizeEmail · method · L85-L87 — private static String normalizeEmail(String email)
- firstNonBlank · method · L89-L91 — private static String firstNonBlank(String value, String fallback)
