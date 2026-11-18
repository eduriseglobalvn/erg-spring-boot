# src/main/java/com/erg/ergspringboot/platform/security/EffectivePermissionResolver.java

- EffectivePermissionResolver · class · L29-L93 — public final class EffectivePermissionResolver
- EffectivePermissionResolver · method · L31-L32 — private EffectivePermissionResolver()
- resolve · method · L34-L39 — public static Result resolve(User user, Collection<UserRoleAssignment> activeAssignments, OffsetDateTime now)
- resolve · method · L41-L75 — public static Result resolve( Collection<Role> roles, Collection<UserPermissionOverride> overrides, Collection<UserRoleAssignment> activeAssignments, OffsetDateTime now )
- isGrant · method · L77-L81 — public static boolean isGrant(String grantType)
- isExpired · method · L83-L85 — private static boolean isExpired(UserPermissionOverride override, OffsetDateTime now)
- normalize · method · L87-L89 — private static String normalize(String value)
- Result · struct · L91-L92 — public record Result(List<String> granted, List<String> denied)
