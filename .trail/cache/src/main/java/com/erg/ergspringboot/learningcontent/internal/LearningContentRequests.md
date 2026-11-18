# src/main/java/com/erg/ergspringboot/learningcontent/internal/LearningContentRequests.java

- LearningContentRequests · class · L6-L118 — public final class LearningContentRequests
- LearningContentRequests · method · L8-L9 — private LearningContentRequests()
- CreateContentItemRequest · struct · L11-L18 — public record CreateContentItemRequest( String contentType, String title, String description, String status, String visibility )
- CreateGoogleSlidesLectureRequest · struct · L20-L27 — public record CreateGoogleSlidesLectureRequest( String topicId, String title, String googleSlidesUrl, String status, String visibility )
- UpdateContentItemRequest · struct · L29-L48 — public record UpdateContentItemRequest( String contentType, String title, String description, String status, String visibility, Long expectedVersion, String operationId, String idempotencyKey )
- UpdateContentItemRequest · method · L39-L42 — public UpdateContentItemRequest(String contentType, String title, String description, String status, String visibility)
- withIdempotencyKey · method · L44-L47 — public UpdateContentItemRequest withIdempotencyKey(String key)
- CreateContentAssetRequest · struct · L50-L62 — public record CreateContentAssetRequest( String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata )
- UpdateContentAssetRequest · struct · L64-L90 — public record UpdateContentAssetRequest( String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata, Long expectedVersion, String operationId, String idempotencyKey )
- UpdateContentAssetRequest · method · L79-L84 — public UpdateContentAssetRequest(String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata)
- withIdempotencyKey · method · L86-L89 — public UpdateContentAssetRequest withIdempotencyKey(String key)
- AttachContentAssetRequest · struct · L92-L98 — public record AttachContentAssetRequest( String contentAssetId, String assetRole, Integer sortOrder, Map<String, Object> metadata )
- PlaceContentItemRequest · struct · L100-L106 — public record PlaceContentItemRequest( String contentItemId, String contentRole, Integer sortOrder, String status )
- ReorderTopicContentItemRequest · struct · L108-L112 — public record ReorderTopicContentItemRequest( String placementId, Integer sortOrder )
- ReorderTopicContentItemsRequest · struct · L114-L117 — public record ReorderTopicContentItemsRequest( List<ReorderTopicContentItemRequest> placements )
