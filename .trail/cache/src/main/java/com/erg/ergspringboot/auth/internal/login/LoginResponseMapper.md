# src/main/java/com/erg/ergspringboot/auth/internal/login/LoginResponseMapper.java

- LoginResponseMapper · class · L18-L128 — final class LoginResponseMapper
- LoginResponseMapper · method · L20-L21 — private LoginResponseMapper()
- entitledPortals · method · L27-L60 — static List<String> entitledPortals(List<String> permissions, List<String> roles)
- profile · method · L62-L68 — static ProfileResponse profile(User user)
- sessionResponse · method · L70-L76 — static SessionDeviceResponse sessionResponse(AuthSession session)
- roles · method · L78-L83 — static List<String> roles(Set<Role> roles)
- lifecycle · method · L85-L103 — private static AccountLifecycleResponse lifecycle(User user)
- maskEmail · method · L105-L115 — private static String maskEmail(String email)
- firstNonBlank · method · L117-L119 — private static String firstNonBlank(String value, String fallback)
- toIso · method · L121-L123 — private static String toIso(OffsetDateTime value)
- isBlank · method · L125-L127 — private static boolean isBlank(String value)
