# src/main/java/com/erg/ergspringboot/auth/SessionService.java

- SessionService · class · L33-L183 — @Service public class SessionService
- SessionService · method · L42-L54 — @Autowired public SessionService( AuthSessionRepository sessionRepository, EducationUnitRepository educationUnitRepository, ClassroomRepository classroomRepository, UserPermissionOverrideRepository userPermissionOverrideRepository, UserRoleAssignmentRepository userRoleAssignmentRepository )
- currentSession · method · L56-L75 — @Transactional(readOnly = true) public SessionContextResponse currentSession(String sessionId, String tenantId)
- currentBootstrap · method · L77-L120 — @Transactional(readOnly = true) public SessionBootstrapResponse currentBootstrap(String sessionId, String tenantId, UserAccessContext requestedAccess)
- lifecycle · method · L122-L136 — private AccountLifecycleResponse lifecycle(User user)
- maskEmail · method · L138-L141 — private String maskEmail(String email)
- normalizeTenant · method · L143-L145 — private String normalizeTenant(String tenantId)
- isSessionActive · method · L147-L154 — private boolean isSessionActive(AuthSession session)
- roleNames · method · L156-L167 — private List<String> roleNames(User user)
- permissionEnvelope · method · L169-L176 — private PermissionEnvelope permissionEnvelope(User user)
- effectivePortals · method · L177-L179 — private List<String> effectivePortals(List<String> roles, List<String> grantedPermissions)
- PermissionEnvelope · struct · L181-L182 — private record PermissionEnvelope(List<String> grantedPermissions, List<String> deniedPermissions)
