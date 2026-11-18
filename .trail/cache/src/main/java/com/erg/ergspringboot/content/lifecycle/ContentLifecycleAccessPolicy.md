# src/main/java/com/erg/ergspringboot/content/lifecycle/ContentLifecycleAccessPolicy.java

- ContentLifecycleAccessPolicy · class · L20-L103 — final class ContentLifecycleAccessPolicy
- ContentLifecycleAccessPolicy · method · L27-L30 — ContentLifecycleAccessPolicy(ContentLifecycleTransitionRepository transitions, AuthorizationOperations authorization)
- requireAccess · method · L32-L47 — void requireAccess(UserAccessContext access, String resourceId)
- authorize · method · L49-L66 — void authorize(LifecycleState target, LifecycleResourceKind kind, String tenantId)
- hasPermission · method · L68-L81 — private boolean hasPermission(ErgPrincipal principal, String required, LifecycleResourceKind kind, String tenantId)
- enforceApprovalSeparation · method · L83-L89 — void enforceApprovalSeparation(String tenantId, String actorId, LifecycleResourceKind kind, String resourceId, LifecycleState target)
- hasElevatedPermission · method · L91-L99 — private boolean hasElevatedPermission()
- blankToNull · method · L101-L101 — private String blankToNull(String value)
- normalize · method · L102-L102 — private String normalize(String value)
