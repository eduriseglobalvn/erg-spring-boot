# src/main/java/com/erg/ergspringboot/platform/security/PermissionAuthorizationManager.java

- PermissionAuthorizationManager · class · L12-L52 — @Component public class PermissionAuthorizationManager
- PermissionAuthorizationManager · method · L17-L19 — public PermissionAuthorizationManager(AuthorizationOperations authorization)
- require · method · L21-L35 — public AuthorizationDecision require( String permission, Supplier<? extends Authentication> authenticationSupplier, RequestAuthorizationContext context )
- requireAny · method · L37-L51 — public AuthorizationDecision requireAny( Supplier<? extends Authentication> authenticationSupplier, RequestAuthorizationContext context, List<String> permissions )
