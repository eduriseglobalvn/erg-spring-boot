# src/main/java/com/erg/ergspringboot/platform/security/LegacyNamespacePolicy.java

- LegacyNamespacePolicy · class · L11-L61 — public final class LegacyNamespacePolicy
- LegacyNamespacePolicy · method · L21-L21 — private LegacyNamespacePolicy()
- isLegacyNamespace · method · L23-L25 — public static boolean isLegacyNamespace(String value)
- alias · method · L31-L36 — public static Optional<LegacyAlias> alias(String value)
- aliases · method · L38-L40 — public static List<LegacyAlias> aliases()
- isCompatibilityActive · method · L42-L44 — public static boolean isCompatibilityActive(String value, LocalDate today)
- isPublicWorkspaceVocabulary · method · L46-L52 — public static boolean isPublicWorkspaceVocabulary(String value)
- LegacyAlias · struct · L54-L60 — public record LegacyAlias( String alias, String canonicalWorkspace, LocalDate sunset, String successor )
