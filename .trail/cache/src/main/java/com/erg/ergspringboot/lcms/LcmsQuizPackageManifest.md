# src/main/java/com/erg/ergspringboot/lcms/LcmsQuizPackageManifest.java

- LcmsQuizPackageManifest · struct · L12-L74 — public record LcmsQuizPackageManifest( String manifestVersion, String artifactType, String tenantId, String quizId, String quizVersionId, String versionLabel, int versionNumber, int schemaVersion, String gradingMode, boolean offlineGradable, String packageId, String packageFormat, String contentHash, String signature, String publicKeyId, String signatureAlgorithm, String minRuntimeVersion, String downloadUrl, Long sizeBytes, String releaseChannel, String expiresAt, boolean portableReady, String etag, String generatedAt )
- fromBundle · method · L39-L69 — public static LcmsQuizPackageManifest fromBundle(LcmsQuizBundleResponse bundle)
- normalizeChannel · method · L71-L73 — private static String normalizeChannel(String value)
