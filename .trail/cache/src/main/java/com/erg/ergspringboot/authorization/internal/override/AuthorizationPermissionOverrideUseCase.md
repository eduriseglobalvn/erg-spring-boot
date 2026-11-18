# src/main/java/com/erg/ergspringboot/authorization/internal/override/AuthorizationPermissionOverrideUseCase.java

- AuthorizationPermissionOverrideUseCase · class · L25-L102 — @Service public class AuthorizationPermissionOverrideUseCase
- AuthorizationPermissionOverrideUseCase · method · L33-L40 — public AuthorizationPermissionOverrideUseCase(UserRepository users, PermissionRepository permissions, UserPermissionOverrideRepository overrides, AuthorizationMutationAuditService audit)
- setMutationAuditService · method · L42-L42 — public void setMutationAuditService(AuthorizationMutationAuditService audit)
- add · method · L44-L64 — @Transactional public PermissionOverrideResponse add(String userId, AddPermissionOverrideRequest request, String actorId, String tenantId, UserAuditContext context)
- delete · method · L66-L77 — @Transactional public void delete(String userId, String overrideId, String tenantId, UserAuditContext context)
- scopedUser · method · L79-L82 — private com.erg.ergspringboot.users.persistence.User scopedUser(String userId, String tenantId)
- toResponse · method · L83-L86 — private PermissionOverrideResponse toResponse(UserPermissionOverride value)
- normalizeGrantType · method · L87-L91 — private String normalizeGrantType(String value)
- mutationAudit · method · L92-L95 — private AuthorizationMutationAuditService mutationAudit()
- requiredContext · method · L96-L100 — private UserAuditContext requiredContext(UserAuditContext context)
- normalize · method · L101-L101 — private String normalize(String value)
