# src/main/java/com/erg/ergspringboot/learningcontent/api/LearningContentResponses.java

- LearningContentResponses · class · L11-L90 — public final class LearningContentResponses
- LearningContentResponses · method · L13-L14 — private LearningContentResponses()
- ContentItemResponse · struct · L16-L30 — public record ContentItemResponse( String id, String tenantId, OffsetDateTime createdAt, OffsetDateTime updatedAt, String contentType, String title, String description, String status, String visibility, String ownerId, String createdBy, String updatedBy )
- ContentAssetResponse · struct · L32-L50 — public record ContentAssetResponse( String id, String tenantId, OffsetDateTime createdAt, OffsetDateTime updatedAt, String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata, String createdBy, String updatedBy )
- ContentItemAssetResponse · struct · L52-L64 — public record ContentItemAssetResponse( String id, String tenantId, OffsetDateTime createdAt, OffsetDateTime updatedAt, String contentItemId, String contentAssetId, String assetRole, Integer sortOrder, Map<String, Object> metadata, String createdBy )
- TopicContentItemResponse · struct · L66-L78 — public record TopicContentItemResponse( String id, String tenantId, OffsetDateTime createdAt, OffsetDateTime updatedAt, String topicId, String contentItemId, String contentRole, Integer sortOrder, String status, String createdBy )
- GoogleSlidesLectureResponse · struct · L80-L86 — public record GoogleSlidesLectureResponse( ContentItemResponse contentItem, ContentAssetResponse contentAsset, ContentItemAssetResponse assetLink, TopicContentItemResponse placement )
- DeletedResponse · struct · L88-L89 — public record DeletedResponse(boolean deleted)
