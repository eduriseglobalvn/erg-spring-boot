# src/main/java/com/erg/ergspringboot/users/internal/roleassignment/UserRoleAssignmentUseCase.java

- UserRoleAssignmentUseCase · class · L38-L74 — @Service public class UserRoleAssignmentUseCase
- UserRoleAssignmentUseCase · method · L44-L46 — public UserRoleAssignmentUseCase(UserRepository users,RoleRepository roles,PermissionRepository permissions, UserPermissionOverrideRepository overrides,UserActivityRepository activities,RoleAssignmentAudit authz)
- assignRoles · method · L47-L54 — @Transactional public UserResponse assignRoles(String userId,String tenantId,AdminAssignRolesRequest request, UserAuditContext audit,ErgPrincipal actor)
- assignPermissions · method · L55-L56 — @Transactional public PermissionOverrideResponse assignPermissions(String userId,String tenantId,AdminAssignPermissionsRequest request,UserAuditContext audit)
- assignPermissions · method · L57-L65 — @Transactional public PermissionOverrideResponse assignPermissions(String userId,String tenantId,AdminAssignPermissionsRequest request,UserAuditContext audit,ErgPrincipal actor)
- find · method · L66-L66 — private User find(String id,String tenant)
- record · method · L67-L67 — private void record(User target,UserAuditContext audit,String action,Map<String,Object> before,Map<String,Object> after)
- response · method · L68-L68 — private UserResponse response(User u)
- lifecycle · method · L69-L69 — private AccountLifecycleResponse lifecycle(User u)
- roleNames · method · L70-L70 — private List<String> roleNames(Set<Role> r)
- grant · method · L71-L71 — private String grant(String v)
- blank · method · L72-L72 — private boolean blank(String v)
- iso · method · L72-L72 — private String iso(OffsetDateTime v)
- parse · method · L72-L72 — private OffsetDateTime parse(String v)
- tenant · method · L72-L72 — private String tenant(String v)
- trim · method · L72-L72 — private String trim(String v)
- legacy · method · L73-L73 — private UserAuditContext legacy(UserAuditContext c)
