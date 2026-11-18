# src/main/java/com/erg/ergspringboot/auth/internal/login/AuthLoginUseCase.java

- AuthLoginUseCase · class · L29-L146 — @Service public class AuthLoginUseCase
- AuthLoginUseCase · method · L40-L49 — public AuthLoginUseCase( UserRepository users, AuthSessionRepository sessions, AuthLoginAttemptRepository attempts, PasswordService passwords, AuthTokenService tokens)
- AuthLoginUseCase · method · L51-L63 — @Autowired public AuthLoginUseCase( UserRepository users, AuthSessionRepository sessions, AuthLoginAttemptRepository attempts, PasswordService passwords, AuthTokenService tokens, ObjectProvider<MeterRegistry> meterRegistry, LoginFailureEnforcementService failureEnforcement, AuthLoginRateLimiter rateLimiter)
- AuthLoginUseCase · method · L65-L80 — private AuthLoginUseCase( UserRepository users, AuthSessionRepository sessions, AuthLoginAttemptRepository attempts, PasswordService passwords, AuthTokenService tokens, Optional<MeterRegistry> meterRegistry, LoginFailureEnforcementService failureEnforcement, AuthLoginRateLimiter rateLimiter)
- setSecurityEventRepository · method · L82-L85 — @Autowired(required = false) public void setSecurityEventRepository(SecurityEventRepository securityEvents)
- setAuthProperties · method · L87-L92 — @Autowired public void setAuthProperties(ErgAuthProperties properties)
- setLoginFailureEnforcementService · method · L95-L99 — public void setLoginFailureEnforcementService(LoginFailureEnforcementService failureEnforcement)
- setAuthLoginRateLimiter · method · L102-L104 — public void setAuthLoginRateLimiter(AuthLoginRateLimiter rateLimiter)
- setUserRoleAssignmentRepository · method · L106-L109 — @Autowired(required = false) public void setUserRoleAssignmentRepository(UserRoleAssignmentRepository roleAssignments)
- login · method · L111-L133 — @Transactional public AuthResponse login(LoginRequest request, AuthClientContext context)
- normalizeIdentifier · method · L135-L137 — private String normalizeIdentifier(String identifier)
- normalizePortal · method · L139-L145 — private String normalizePortal(String portal)
