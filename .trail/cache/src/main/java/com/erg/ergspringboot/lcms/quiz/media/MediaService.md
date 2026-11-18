# src/main/java/com/erg/ergspringboot/lcms/quiz/media/MediaService.java

- MediaService · class · L23-L147 — @Service public class MediaService
- MediaService · method · L40-L43 — public MediaService(MediaAssetRepository mediaAssetRepository, MediaStorageAdapter storageAdapter)
- presign · method · L45-L54 — public MediaPresignResponse presign(String tenantId, String userId, MediaPresignRequest request)
- provision · method · L56-L84 — private MediaPresignResponse provision( String tenantId, String userId, String sha256, String mimeType, long byteSize, String originalName )
- storeSignedUpload · method · L86-L88 — public boolean storeSignedUpload(String uploadUrl, String tenantId, String mimeType, byte[] bytes)
- commit · method · L90-L114 — public MediaCommitResponse commit(String tenantId, MediaCommitRequest request)
- normalizedSha · method · L116-L125 — private String normalizedSha(String sha256)
- validatedImageType · method · L127-L136 — private String validatedImageType(String mimeType)
- validatedSize · method · L138-L146 — private long validatedSize(Long byteSize)
