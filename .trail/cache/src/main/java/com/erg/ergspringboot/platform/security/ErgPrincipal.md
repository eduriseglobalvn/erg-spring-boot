# src/main/java/com/erg/ergspringboot/platform/security/ErgPrincipal.java

- ErgPrincipal · struct · L6-L73 — public record ErgPrincipal( String userId, String sessionId, String tenantId, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals, String accountType, String accessLevel, Map<String, Object> attributes )
- authenticated · method · L27-L41 — public static ErgPrincipal authenticated( String userId, String sessionId, String tenantId, List<String> roles, List<String> permissions, List<String> deniedPermissions, List<String> portals, String accountType, String accessLevel, Map<String, Object> attributes )
- systemAdmin · method · L43-L56 — public static ErgPrincipal systemAdmin()
- immutableList · method · L58-L60 — private static List<String> immutableList(List<String> values)
- immutableAttributes · method · L62-L72 — private static Map<String, Object> immutableAttributes(Map<String, Object> values)
