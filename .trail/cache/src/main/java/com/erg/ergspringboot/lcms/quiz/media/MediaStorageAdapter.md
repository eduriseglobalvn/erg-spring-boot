# src/main/java/com/erg/ergspringboot/lcms/quiz/media/MediaStorageAdapter.java

- MediaStorageAdapter · interface · L13-L38 — public interface MediaStorageAdapter
- StoredObject · struct · L15-L16 — record StoredObject(long byteSize, String sha256, String mimeType)
- storageKey · method · L19-L19 — String storageKey(String tenantId, String sha256, String mimeType);
- presignUpload · method · L22-L22 — String presignUpload(String storageKey, String mimeType, long byteSize);
- isAuthorizedUpload · method · L25-L25 — boolean isAuthorizedUpload(String uploadUrl, String tenantId, String mimeType, long byteSize);
- publicUrl · method · L28-L28 — String publicUrl(String storageKey);
- headObject · method · L31-L31 — Optional<StoredObject> headObject(String storageKey);
- storeAuthorizedUpload · method · L33-L37 — default boolean storeAuthorizedUpload( String uploadUrl, String tenantId, String mimeType, byte[] bytes )
