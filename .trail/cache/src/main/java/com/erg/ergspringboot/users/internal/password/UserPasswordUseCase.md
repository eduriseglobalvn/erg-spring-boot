# src/main/java/com/erg/ergspringboot/users/internal/password/UserPasswordUseCase.java

- UserPasswordUseCase · class · L26-L97 — @Service public class UserPasswordUseCase
- UserPasswordUseCase · method · L34-L40 — public UserPasswordUseCase(UserRepository users, AuthSessionRepository sessions, UserActivityRepository activities, CredentialHasher passwordService)
- change · method · L42-L65 — @Transactional public PasswordChangeResponse change(String userId, String tenantId, String currentSessionId, ChangePasswordRequest request, UserAuditContext audit)
- record · method · L67-L82 — private void record(User target, UserAuditContext audit, boolean previousMustChange, String previousStatus, int revoked)
- lifecycle · method · L84-L94 — private AccountLifecycleResponse lifecycle(User user)
- tenant · method · L95-L95 — private String tenant(String value)
- blank · method · L96-L96 — private boolean blank(String value)
