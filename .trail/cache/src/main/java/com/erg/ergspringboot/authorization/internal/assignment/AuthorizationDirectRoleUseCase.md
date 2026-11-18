# src/main/java/com/erg/ergspringboot/authorization/internal/assignment/AuthorizationDirectRoleUseCase.java

- AuthorizationDirectRoleUseCase · class · L20-L33 — @Service public class AuthorizationDirectRoleUseCase
- AuthorizationDirectRoleUseCase · method · L23-L23 — public AuthorizationDirectRoleUseCase(UserRepository users,RoleRepository roles,AuthorizationMutationAuditService audit)
- setMutationAuditService · method · L24-L24 — public void setMutationAuditService(AuthorizationMutationAuditService audit)
- assign · method · L25-L25 — @Transactional public RoleResponse assign(String userId,String tenant,List<String> roleIds,ErgPrincipal actor,UserAuditContext context)
- remove · method · L26-L26 — @Transactional public void remove(String userId,String roleId,String tenant,ErgPrincipal actor,UserAuditContext context)
- bulk · method · L27-L27 — @Transactional public long bulk(BulkAssignRoleRequest request,String tenant,ErgPrincipal actor,UserAuditContext context)
- find · method · L28-L28 — private User find(String id,String tenant)
- resolve · method · L29-L29 — private List<Role> resolve(List<String> ids)
- response · method · L30-L30 — private RoleResponse response(Role r)
- required · method · L31-L31 — private UserAuditContext required(ErgPrincipal a,UserAuditContext c)
- normalize · method · L32-L32 — private String normalize(String v)
