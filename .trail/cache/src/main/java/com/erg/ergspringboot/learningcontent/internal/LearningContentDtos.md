# src/main/java/com/erg/ergspringboot/learningcontent/internal/LearningContentDtos.java

- LearningContentDtos · class · L11-L70 — public final class LearningContentDtos
- LearningContentDtos · method · L13-L14 — private LearningContentDtos()
- GoogleSlidesLectureResponse · struct · L16-L22 — public record GoogleSlidesLectureResponse( ContentItem contentItem, ContentAsset contentAsset, ContentItemAsset assetLink, TopicContentItem placement )
- ContentItemListResponse · struct · L24-L28 — public record ContentItemListResponse( List<ContentItemResponse> items, long total )
- ContentItemResponse · struct · L30-L43 — public record ContentItemResponse( String id, String contentType, String title, String description, String status, String visibility, String ownerId, OffsetDateTime createdAt, OffsetDateTime updatedAt, List<ContentAssetResponse> assets, List<TopicContentPlacementResponse> placements )
- ContentAssetResponse · struct · L45-L60 — public record ContentAssetResponse( String id, String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata, String assetRole, Integer sortOrder )
- TopicContentPlacementResponse · struct · L62-L69 — public record TopicContentPlacementResponse( String id, String topicId, String contentRole, Integer sortOrder, String status )
