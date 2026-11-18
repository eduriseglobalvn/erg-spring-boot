# src/main/java/com/erg/ergspringboot/platform/security/AuthorizationCapabilityPolicy.java

- AuthorizationCapabilityPolicy · class · L13-L64 — public final class AuthorizationCapabilityPolicy
- hasWorkspace · method · L15-L28 — public boolean hasWorkspace(ErgPrincipal principal, String requestedPortal)
- tenantMatches · method · L30-L36 — public boolean tenantMatches(ErgPrincipal principal, String requestedTenant)
- canAccessScope · method · L38-L46 — public boolean canAccessScope(ErgPrincipal principal, String scopeType, String scopeId)
- isPlatformWide · method · L49-L55 — public boolean isPlatformWide(ErgPrincipal principal)
- isPermissionWildcardAllowed · method · L57-L59 — public boolean isPermissionWildcardAllowed(ErgPrincipal principal, String grant)
- normalize · method · L61-L63 — private String normalize(String value)
