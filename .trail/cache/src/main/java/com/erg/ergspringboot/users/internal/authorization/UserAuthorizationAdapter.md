# src/main/java/com/erg/ergspringboot/users/internal/authorization/UserAuthorizationAdapter.java

- UserAuthorizationAdapter · class · L17-L87 — @Service public final class UserAuthorizationAdapter implements UserAuthorizationPort
- UserAuthorizationAdapter · method · L23-L27 — public UserAuthorizationAdapter( UserRepository users, UserPermissionOverrideRepository overrides)
- find · method · L29-L34 — @Override public Optional<UserAuthorizationProjection> find(String userId, String tenantId)
- findOverrides · method · L36-L42 — @Override public List<UserPermissionOverrideProjection> findOverrides(String userId, String tenantId)
- snapshot · method · L44-L68 — private UserAuthorizationProjection snapshot(String userId, String tenantId)
- findOverridesWithoutExistenceCheck · method · L70-L72 — private List<UserPermissionOverrideProjection> findOverridesWithoutExistenceCheck(String userId)
- map · method · L74-L78 — private UserPermissionOverrideProjection map(UserPermissionOverride value)
- normalizeTenant · method · L80-L82 — private String normalizeTenant(String value)
- nonBlank · method · L84-L86 — private boolean nonBlank(String value)
