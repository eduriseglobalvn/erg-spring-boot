# src/main/java/com/erg/ergspringboot/users/EmployeeOperations.java

- EmployeeOperations · class · L10-L32 — @Service public class EmployeeOperations
- EmployeeOperations · method · L15-L18 — public EmployeeOperations(EmployeeManagementService management, EmployeeSecurityActivityService security)
- listEmployees · method · L20-L21 — public EmployeeListResponse listEmployees(String tenantId, Integer page, Integer limit, String search, String status, String role)
- listUnifiedFeed · method · L22-L23 — public SecurityFeedPageResponse listUnifiedFeed(String tenantId, String userId, String sourceType, Integer page, Integer limit)
- listSecurityEvents · method · L24-L26 — public SecurityEventPageResponse listSecurityEvents(String userId, String tenantId, Integer page, Integer limit)
- createEmployee · method · L27-L28 — public EmployeeCreatedResponse createEmployee(String tenantId, CreateEmployeeRequest request, UserAuditContext audit)
- getEmployee · method · L29-L29 — public EmployeeDetailResponse getEmployee(String userId, String tenantId)
- updateEmployee · method · L30-L31 — public EmployeeDetailResponse updateEmployee(String userId, String tenantId, UpdateEmployeeRequest request, UserAuditContext audit)
