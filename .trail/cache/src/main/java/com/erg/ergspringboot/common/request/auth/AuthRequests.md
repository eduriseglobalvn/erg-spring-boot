# src/main/java/com/erg/ergspringboot/common/request/auth/AuthRequests.java

- AuthRequests · class · L6-L28 — public final class AuthRequests
- AuthRequests · method · L8-L9 — private AuthRequests()
- LoginRequest · struct · L11-L20 — public record LoginRequest( @NotBlank @Size(max = 254) String identifier, @NotBlank String password, String deviceId, String deviceName, String deviceFingerprint, String portal, Boolean rememberMe )
- RefreshRequest · struct · L22-L26 — public record RefreshRequest( @NotBlank String refreshToken, String deviceId )
