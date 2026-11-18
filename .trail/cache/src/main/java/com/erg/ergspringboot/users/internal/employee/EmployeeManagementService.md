# src/main/java/com/erg/ergspringboot/users/internal/employee/EmployeeManagementService.java

- EmployeeManagementService · class · L46-L330 — @Service public class EmployeeManagementService
- EmployeeManagementService · method · L58-L76 — public EmployeeManagementService( UserOperations userOperations, EmployeeProfileRepository profileRepository, UserRepository userRepository, UserActivityRepository activityRepository, AuthSessionRepository sessionRepository, SecurityEventRepository securityEventRepository, UserRoleAssignmentRepository roleAssignmentRepository, ScopedRoleAssigner scopedRoleAssignmentService )
- listEmployees · method · L78-L115 — @Transactional(readOnly = true) public EmployeeListResponse listEmployees( String tenantId, Integer page, Integer limit, String search, String status, String role )
- createEmployee · method · L117-L151 — @Transactional public EmployeeCreatedResponse createEmployee( String tenantId, CreateEmployeeRequest request, UserAuditContext auditContext )
- getEmployee · method · L153-L162 — @Transactional(readOnly = true) public EmployeeDetailResponse getEmployee(String userId, String tenantId)
- updateEmployee · method · L164-L191 — @Transactional public EmployeeDetailResponse updateEmployee( String userId, String tenantId, UpdateEmployeeRequest request, UserAuditContext auditContext )
- upsertProfile · method · L193-L222 — private EmployeeProfile upsertProfile(String userId, String tenantId, EmployeeProfileRequest request)
- recordAudit · method · L224-L243 — private void recordAudit( User target, UserAuditContext context, Map<String, Object> before, Map<String, Object> after )
- recordCreatedAudit · method · L245-L263 — private void recordCreatedAudit( User target, EmployeeProfile profile, UserAuditContext context )
- snapshot · method · L265-L278 — private Map<String, Object> snapshot(User user, EmployeeProfile profile)
- toProfileResponse · method · L280-L288 — private EmployeeProfileResponse toProfileResponse(EmployeeProfile profile)
- toEmployeeListItem · method · L290-L321 — private EmployeeListItemResponse toEmployeeListItem( UserItemResponse user, EmployeeProfile profile, List<AuthSession> sessions, List<UserRoleAssignment> assignments, SecurityEvent risk )
- normalizeTenant · method · L323-L325 — private String normalizeTenant(String tenantId)
- trimToNull · method · L327-L329 — private String trimToNull(String value)
