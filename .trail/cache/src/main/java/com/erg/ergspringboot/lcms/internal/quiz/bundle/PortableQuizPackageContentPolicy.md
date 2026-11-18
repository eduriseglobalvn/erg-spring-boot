# src/main/java/com/erg/ergspringboot/lcms/internal/quiz/bundle/PortableQuizPackageContentPolicy.java

- PortableQuizPackageContentPolicy · class · L13-L130 — final class PortableQuizPackageContentPolicy
- PortableQuizPackageContentPolicy · method · L18-L19 — private PortableQuizPackageContentPolicy()
- assetsWithinBounds · method · L21-L23 — static boolean assetsWithinBounds(Object value)
- sanitizedRuntime · method · L25-L27 — static Map<String, Object> sanitizedRuntime(Object value, boolean stripAnswerKey)
- containsExternalAssetReference · method · L29-L45 — static boolean containsExternalAssetReference(Object value, String field)
- inspectAssets · method · L47-L51 — private static AssetBounds inspectAssets(Object value)
- inspectAssets · method · L53-L76 — @SuppressWarnings("unchecked") private static void inspectAssets(Object value, AssetBounds bounds, int depth)
- copyAndSanitize · method · L78-L88 — @SuppressWarnings("unchecked") private static Map<String, Object> copyAndSanitize(Object value, boolean stripAnswerKey)
- sanitizeValue · method · L90-L96 — private static Object sanitizeValue(Object value, boolean stripAnswerKey)
- isSensitiveKey · method · L98-L108 — private static boolean isSensitiveKey(String key)
- isAnswerKey · method · L110-L113 — private static boolean isAnswerKey(String key)
- safeDownloadUrl · method · L115-L119 — static String safeDownloadUrl(String value)
- AssetBounds · class · L121-L129 — private static final class AssetBounds
- valid · method · L126-L128 — private boolean valid()
