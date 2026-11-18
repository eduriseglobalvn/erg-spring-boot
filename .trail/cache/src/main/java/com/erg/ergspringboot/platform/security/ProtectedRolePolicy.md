# src/main/java/com/erg/ergspringboot/platform/security/ProtectedRolePolicy.java

- ProtectedRolePolicy · class · L13-L99 — public final class ProtectedRolePolicy
- assertRoleDefinitionAllowed · method · L18-L26 — public void assertRoleDefinitionAllowed(String roleName)
- assertCanGrant · method · L28-L41 — public void assertCanGrant(ErgPrincipal actor, Collection<Role> roles)
- assertCanManageDefinition · method · L43-L48 — public void assertCanManageDefinition(ErgPrincipal actor, Role role)
- assertCanGrantPermissions · method · L54-L65 — public void assertCanGrantPermissions(ErgPrincipal actor, String targetUserId, Collection<String> permissionNames)
- assertCanManageRoleDefinitions · method · L68-L70 — public void assertCanManageRoleDefinitions(ErgPrincipal actor)
- isPrivilegedPermission · method · L72-L75 — public boolean isPrivilegedPermission(String permissionName)
- assertPlatformWildcard · method · L77-L85 — private void assertPlatformWildcard(ErgPrincipal actor, String operation)
- isProtectedRole · method · L87-L89 — public boolean isProtectedRole(Role role)
- isProtectedRole · method · L91-L94 — public boolean isProtectedRole(String roleName)
- normalize · method · L96-L98 — private String normalize(String value)
