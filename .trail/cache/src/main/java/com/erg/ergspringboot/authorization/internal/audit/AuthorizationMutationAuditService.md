# src/main/java/com/erg/ergspringboot/authorization/internal/audit/AuthorizationMutationAuditService.java

- AuthorizationMutationAuditService · class · L27-L261 — @Service public class AuthorizationMutationAuditService implements RoleAssignmentAudit
- AuthorizationMutationAuditService · method · L35-L46 — @Autowired public AuthorizationMutationAuditService( UserRepository userRepository, UserActivityRepository activityRepository, SecurityEventRepository securityEventRepository, AuditOperations auditOperations )
- AuthorizationMutationAuditService · method · L49-L55 — public AuthorizationMutationAuditService( UserRepository userRepository, UserActivityRepository activityRepository, SecurityEventRepository securityEventRepository )
- authorizationChanged · method · L57-L79 — @Override @Transactional public void authorizationChanged( Collection<UserRef> users, String roleId, String reason, UserAuditContext context )
- applyBatch · method · L81-L124 — private void applyBatch( String tenantId, List<String> userIds, String roleId, String reason, UserAuditContext context)
- recordRoleMutation · method · L126-L171 — @Transactional public void recordRoleMutation( String tenantId, String roleId, String action, UserAuditContext context, Map<String, Object> details )
- targetActivity · method · L173-L194 — private UserActivity targetActivity( User target, String roleId, String reason, long oldVersion, long newVersion, UserAuditContext context )
- versionEvent · method · L196-L216 — private SecurityEvent versionEvent( User target, String roleId, String reason, long oldVersion, long newVersion, UserAuditContext context )
- versionMetadata · method · L218-L233 — private Map<String, Object> versionMetadata( String roleId, String reason, long oldVersion, long newVersion, UserAuditContext context )
- requiredActor · method · L235-L240 — private String requiredActor(UserAuditContext context)
- normalizeTenant · method · L242-L244 — private String normalizeTenant(String tenantId)
- idempotencyKey · method · L246-L260 — private String idempotencyKey( String prefix, String tenantId, String roleId, String action, UserAuditContext context, List<String> userIds )
