# src/main/java/com/erg/ergspringboot/users/UserAuthorizationProjection.java

- UserAuthorizationProjection · struct · L6-L34 — public record UserAuthorizationProjection( String userId, String tenantId, List<String> roleNames, List<String> rolePermissions, List<String> grantedPermissions, List<String> deniedPermissions)
- effectivePermissions · method · L27-L33 — public List<String> effectivePermissions()
