# src/main/java/com/erg/ergspringboot/learningstandards/XapiStatementPolicy.java

- XapiStatementPolicy · class · L7-L50 — public final class XapiStatementPolicy
- XapiStatementPolicy · method · L11-L12 — private XapiStatementPolicy()
- validate · method · L14-L25 — public static Validation validate(String statementId, String actorId, String verb, String objectId, String payloadSha256)
- actorHash · method · L27-L29 — public static String actorHash(String actorId)
- bounded · method · L31-L33 — private static boolean bounded(String value, int max)
- absoluteHttpUri · method · L35-L43 — private static boolean absoluteHttpUri(String value)
- Validation · struct · L45-L49 — public record Validation(boolean valid, String reason)
- invalid · method · L46-L48 — static Validation invalid(String reason)
