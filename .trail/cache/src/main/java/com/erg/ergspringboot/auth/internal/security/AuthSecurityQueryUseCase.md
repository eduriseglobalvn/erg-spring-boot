# src/main/java/com/erg/ergspringboot/auth/internal/security/AuthSecurityQueryUseCase.java

- AuthSecurityQueryUseCase · class · L21-L135 — @Service @Transactional(readOnly = true) public class AuthSecurityQueryUseCase
- AuthSecurityQueryUseCase · method · L33-L35 — public AuthSecurityQueryUseCase(AuthLoginAttemptRepository attempts)
- loginAttempts · method · L37-L49 — public List<LoginAttemptResponse> loginAttempts(String userId, String email)
- ipStatus · method · L52-L54 — public IpSecurityStatusResponse ipStatus(String email, AuthClientContext context)
- ipStatus · method · L56-L99 — public IpSecurityStatusResponse ipStatus(String email, AuthClientContext context, ErgPrincipal actor)
- response · method · L101-L118 — private LoginAttemptResponse response(AuthLoginAttempt attempt)
- normalizeEmail · method · L120-L122 — private String normalizeEmail(String email)
- now · method · L124-L126 — private OffsetDateTime now()
- toIso · method · L128-L130 — private String toIso(OffsetDateTime value)
- isBlank · method · L132-L134 — private boolean isBlank(String value)
