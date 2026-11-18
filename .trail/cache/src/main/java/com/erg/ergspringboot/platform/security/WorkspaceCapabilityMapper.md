# src/main/java/com/erg/ergspringboot/platform/security/WorkspaceCapabilityMapper.java

- WorkspaceCapabilityMapper · class · L10-L197 — public final class WorkspaceCapabilityMapper
- WorkspaceCapabilityMapper · method · L11-L11 — private WorkspaceCapabilityMapper()
- fromLegacyPortal · method · L13-L22 — public static Optional<WorkspaceCapability> fromLegacyPortal(String portal)
- canonicalWorkspaces · method · L24-L26 — public static List<String> canonicalWorkspaces(List<String> portals)
- canonicalWorkspaces · method · L34-L48 — public static List<String> canonicalWorkspaces( List<String> portals, List<String> roles, List<String> permissions )
- canonicalWorkspacesFromVerifiedGrants · method · L55-L68 — public static List<String> canonicalWorkspacesFromVerifiedGrants( List<String> roles, List<String> permissions, List<String> deniedPermissions)
- legacyPortalsFor · method · L75-L94 — public static List<String> legacyPortalsFor( List<String> portals, List<String> roles, List<String> permissions )
- addTokens · method · L96-L102 — private static void addTokens(Set<WorkspaceCapability> capabilities, List<String> values)
- addVerifiedTokens · method · L104-L110 — private static void addVerifiedTokens(Set<WorkspaceCapability> capabilities, List<String> values)
- removeDenied · method · L112-L121 — private static void removeDenied(Set<WorkspaceCapability> capabilities, List<String> deniedPermissions)
- isPlatformWide · method · L127-L131 — public static boolean isPlatformWide(List<String> roles, List<String> permissions, List<String> deniedPermissions)
- containsNormalized · method · L133-L139 — private static boolean containsNormalized(List<String> values, String... expected)
- fromCapabilityToken · method · L142-L167 — private static Optional<WorkspaceCapability> fromCapabilityToken(String value)
- fromVerifiedCapabilityToken · method · L169-L196 — private static Optional<WorkspaceCapability> fromVerifiedCapabilityToken(String value)
