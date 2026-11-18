# src/main/java/com/erg/ergspringboot/authorization/internal/assignment/ScopedRoleAssignmentService.java

- ScopedRoleAssignmentService · class · L27-L171 — @Service public class ScopedRoleAssignmentService implements ScopedRoleAssigner
- ScopedRoleAssignmentService · method · L36-L46 — public ScopedRoleAssignmentService( UserRoleAssignmentRepository assignmentRepository, RoleRepository roleRepository, UserRepository userRepository, AuthorizationMutationAuditService mutationAuditService )
- assign · method · L48-L56 — @Transactional public ScopedRoleAssignmentResponse assign( String userId, String tenantId, AssignScopedRoleRequest request, ErgPrincipal actor )
- assign · method · L58-L104 — @Override @Transactional public ScopedRoleAssignmentResponse assign( String userId, String tenantId, AssignScopedRoleRequest request, ErgPrincipal actor, UserAuditContext auditContext )
- revoke · method · L106-L144 — @Transactional public ScopedRoleAssignmentResponse revoke( String userId, String assignmentId, String tenantId, RevokeScopedRoleRequest request, ErgPrincipal actor, UserAuditContext auditContext )
- toResponse · method · L146-L153 — private ScopedRoleAssignmentResponse toResponse(UserRoleAssignment assignment, Role role)
- actorContext · method · L155-L157 — private UserAuditContext actorContext(ErgPrincipal actor)
- revokeReason · method · L159-L162 — private String revokeReason(RevokeScopedRoleRequest request)
- normalizeTenant · method · L164-L166 — private String normalizeTenant(String value)
- trimToNull · method · L168-L170 — private String trimToNull(String value)
