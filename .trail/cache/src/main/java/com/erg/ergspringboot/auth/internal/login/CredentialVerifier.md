# src/main/java/com/erg/ergspringboot/auth/internal/login/CredentialVerifier.java

- CredentialVerifier · class · L16-L100 — final class CredentialVerifier
- CredentialVerifier · method · L26-L33 — CredentialVerifier( PasswordService passwords, LoginFailureEnforcementService failureEnforcement, LoginAttemptRecorder attemptRecorder)
- setLoginFailureEnforcementService · method · L35-L37 — void setLoginFailureEnforcementService(LoginFailureEnforcementService failureEnforcement)
- verify · method · L44-L87 — VerifiedLogin verify( Optional<User> found, String identifier, String password, AuthClientContext context, String portal)
- isLocked · method · L89-L92 — private boolean isLocked(User user)
- VerifiedLogin · struct · L98-L99 — record VerifiedLogin(User user, boolean restrictedFirstLogin)
