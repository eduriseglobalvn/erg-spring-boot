# src/main/java/com/erg/ergspringboot/lcms/quiz/media/R2MediaStorageAdapter.java

- R2MediaStorageAdapter · class · L19-L122 — public final class R2MediaStorageAdapter implements MediaStorageAdapter
- R2MediaStorageAdapter · method · L28-L33 — R2MediaStorageAdapter(S3Client client, S3Presigner presigner, String bucket, String publicBaseUrl)
- storageKey · method · L35-L40 — @Override public String storageKey(String tenantId, String sha256, String mimeType)
- presignUpload · method · L42-L59 — @Override public String presignUpload(String storageKey, String mimeType, long byteSize)
- isAuthorizedUpload · method · L61-L75 — @Override public boolean isAuthorizedUpload(String uploadUrl, String tenantId, String mimeType, long byteSize)
- publicUrl · method · L77-L80 — @Override public String publicUrl(String storageKey)
- headObject · method · L82-L95 — @Override public Optional<StoredObject> headObject(String storageKey)
- checksumBase64 · method · L97-L101 — private String checksumBase64(String storageKey)
- extension · method · L103-L112 — private String extension(String mimeType)
- requireText · method · L114-L117 — private static String requireText(String value, String name)
- trimTrailingSlash · method · L119-L121 — private static String trimTrailingSlash(String value)
