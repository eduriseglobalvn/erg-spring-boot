# src/main/java/com/erg/ergspringboot/learningstandards/ScormPackageValidator.java

- ScormPackageValidator · class · L9-L77 — public final class ScormPackageValidator
- ScormPackageValidator · method · L16-L17 — private ScormPackageValidator()
- validate · method · L19-L44 — public static Result validate(String standard, String manifestXml, String launchPath)
- safeArtifactKey · method · L46-L50 — public static boolean safeArtifactKey(String key)
- safeLaunchPath · method · L52-L65 — public static boolean safeLaunchPath(String path)
- required · method · L67-L70 — private static String required(String value, String field)
- Result · struct · L72-L76 — public record Result(boolean valid, String reason, String identifier, String schemaVersion)
- invalid · method · L73-L75 — static Result invalid(String reason)
