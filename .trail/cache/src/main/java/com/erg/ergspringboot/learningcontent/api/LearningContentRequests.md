# src/main/java/com/erg/ergspringboot/learningcontent/api/LearningContentRequests.java

- LearningContentRequests · class · L11-L123 — public final class LearningContentRequests
- LearningContentRequests · method · L13-L14 — private LearningContentRequests()
- CreateContentItemRequest · struct · L16-L23 — public record CreateContentItemRequest( String contentType, String title, String description, String status, String visibility )
- CreateGoogleSlidesLectureRequest · struct · L25-L32 — public record CreateGoogleSlidesLectureRequest( String topicId, String title, String googleSlidesUrl, String status, String visibility )
- UpdateContentItemRequest · struct · L34-L53 — public record UpdateContentItemRequest( String contentType, String title, String description, String status, String visibility, Long expectedVersion, String operationId, String idempotencyKey )
- UpdateContentItemRequest · method · L44-L47 — public UpdateContentItemRequest(String contentType, String title, String description, String status, String visibility)
- withIdempotencyKey · method · L49-L52 — public UpdateContentItemRequest withIdempotencyKey(String key)
- CreateContentAssetRequest · struct · L55-L67 — public record CreateContentAssetRequest( String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata )
- UpdateContentAssetRequest · struct · L69-L95 — public record UpdateContentAssetRequest( String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata, Long expectedVersion, String operationId, String idempotencyKey )
- UpdateContentAssetRequest · method · L84-L89 — public UpdateContentAssetRequest(String assetType, String title, String storageProvider, String storageKey, String storageUrl, String mimeType, Long byteSize, String checksumSha256, String status, Map<String, Object> metadata)
- withIdempotencyKey · method · L91-L94 — public UpdateContentAssetRequest withIdempotencyKey(String key)
- AttachContentAssetRequest · struct · L97-L103 — public record AttachContentAssetRequest( String contentAssetId, String assetRole, Integer sortOrder, Map<String, Object> metadata )
- PlaceContentItemRequest · struct · L105-L111 — public record PlaceContentItemRequest( String contentItemId, String contentRole, Integer sortOrder, String status )
- ReorderTopicContentItemsRequest · struct · L113-L116 — public record ReorderTopicContentItemsRequest( List<ReorderTopicContentItemRequest> placements )
- ReorderTopicContentItemRequest · struct · L118-L122 — public record ReorderTopicContentItemRequest( String placementId, Integer sortOrder )
