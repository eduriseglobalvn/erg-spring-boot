# src/main/java/com/erg/ergspringboot/users/internal/create/UserProvisioningUseCase.java

- UserProvisioningUseCase · class · L39-L141 — @Service public class UserProvisioningUseCase
- UserProvisioningUseCase · method · L47-L52 — public UserProvisioningUseCase(UserRepository users, AuthSessionRepository sessions, RoleRepository roles, UserAccessScopeRepository scopes, UserActivityRepository activities, CredentialHasher passwords, AccountMailSender mail)
- create · method · L54-L93 — @Transactional public UserCreatedResponse create(AdminCreateUserRequest request, UserAuditContext audit, ErgPrincipal actor)
- reset · method · L95-L114 — @Transactional public CredentialDeliveryResponse reset(String userId, String tenantId, String requestedDelivery, UserAuditContext audit)
- record · method · L116-L126 — private void record(User target, UserAuditContext audit, String action, String description, Map<String,Object> before, Map<String,Object> after)
- lifecycle · method · L127-L134 — private AccountLifecycleResponse lifecycle(User user)
- delivery · method · L135-L136 — private String delivery(String v)
- optionalEmail · method · L137-L137 — private String optionalEmail(String v)
- tenant · method · L138-L138 — private String tenant(String v)
- trim · method · L139-L139 — private String trim(String v)
- blank · method · L140-L140 — private boolean blank(String v)
