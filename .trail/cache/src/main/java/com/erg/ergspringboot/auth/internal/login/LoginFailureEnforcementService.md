# src/main/java/com/erg/ergspringboot/auth/internal/login/LoginFailureEnforcementService.java

- LoginFailureEnforcementService · class · L25-L172 — @Service public class LoginFailureEnforcementService
- LoginFailureEnforcementService · method · L44-L57 — @Autowired public LoginFailureEnforcementService( UserRepository userRepository, AuthSessionRepository sessionRepository, AuthLoginAttemptRepository attemptRepository, ErgAuthProperties properties )
- LoginFailureEnforcementService · method · L60-L66 — public LoginFailureEnforcementService( UserRepository userRepository, AuthSessionRepository sessionRepository, AuthLoginAttemptRepository attemptRepository )
- isTemporarilyLocked · method · L74-L99 — @Transactional(readOnly = true) public boolean isTemporarilyLocked(User user)
- setSecurityEventRepository · method · L101-L104 — @Autowired(required = false) void setSecurityEventRepository(SecurityEventRepository securityEventRepository)
- recordInvalidCredentials · method · L106-L111 — @Transactional(propagation = Propagation.REQUIRES_NEW) public void recordInvalidCredentials( User user, String attemptedEmail, AuthClientContext context, String portal )
- recordFailure · method · L113-L171 — @Transactional(propagation = Propagation.REQUIRES_NEW) public void recordFailure( User user, String attemptedEmail, AuthClientContext context, String portal, String reason, boolean enforceThreshold )
