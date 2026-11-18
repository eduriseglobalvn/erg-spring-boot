# src/main/java/com/erg/ergspringboot/platform/security/AccessScopeAssembler.java

- AccessScopeAssembler · class · L12-L121 — public final class AccessScopeAssembler
- AccessScopeAssembler · method · L19-L20 — private AccessScopeAssembler()
- isEducationUnitScopeType · method · L29-L32 — public static boolean isEducationUnitScopeType(String scopeType)
- appliesToLms · method · L39-L42 — public static boolean appliesToLms(UserAccessScope scope)
- from · method · L44-L57 — public static AccessScopeSet from(ErgPrincipal principal)
- toLegacyAttributes · method · L59-L72 — public static Map<String, Object> toLegacyAttributes(AccessScopeSet scopes)
- mergeLegacyAttributes · method · L74-L82 — public static Map<String, Object> mergeLegacyAttributes( Map<String, ?> baseAttributes, AccessScopeSet scopes )
- values · method · L84-L86 — public static List<String> values(ErgPrincipal principal, String key)
- string · method · L88-L90 — public static String string(ErgPrincipal principal, String key)
- values · method · L92-L101 — private static List<String> values(Map<String, ?> attributes, String key)
- string · method · L103-L109 — private static String string(Map<String, ?> attributes, String key)
- normalized · method · L111-L114 — private static List<String> normalized(Collection<String> values)
- selection · method · L116-L120 — private static String selection(String requested, List<String> managedIds)
