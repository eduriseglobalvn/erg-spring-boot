# src/main/java/com/erg/ergspringboot/learningstandards/LtiLaunchTokenVerifier.java

- LtiLaunchTokenVerifier · interface · L4-L16 — public interface LtiLaunchTokenVerifier
- verify · method · L5-L5 — VerifiedLaunch verify(String signedToken, String nonce, Registration registration);
- validateRegistration · method · L7-L8 — default void validateRegistration(Registration registration)
- Registration · struct · L10-L12 — record Registration(String issuer, String clientId, String deploymentId, String publicKeyPem, String allowedTargetHost)
- VerifiedLaunch · struct · L14-L15 — record VerifiedLaunch(String subject, String targetLinkUri)
