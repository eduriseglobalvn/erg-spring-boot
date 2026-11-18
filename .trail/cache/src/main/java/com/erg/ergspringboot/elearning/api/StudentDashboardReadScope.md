# src/main/java/com/erg/ergspringboot/elearning/api/StudentDashboardReadScope.java

- StudentDashboardReadScope · struct · L7-L53 — public record StudentDashboardReadScope( String userId, String tenantId, String requestedTenantId, String requestedStudentUserId, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals, String accountType, String accessLevel, String requestedClassId )
- StudentDashboardReadScope · method · L21-L37 — public StudentDashboardReadScope( String userId, String tenantId, String requestedTenantId, String requestedStudentUserId, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals, String accountType, String accessLevel )
- toPrincipal · method · L39-L52 — public ErgPrincipal toPrincipal()
