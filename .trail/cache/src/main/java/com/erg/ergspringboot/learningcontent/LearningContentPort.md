# src/main/java/com/erg/ergspringboot/learningcontent/LearningContentPort.java

- LearningContentPort · interface · L20-L49 — public interface LearningContentPort
- createGoogleSlidesLecture · method · L22-L23 — GoogleSlidesLectureResponse createGoogleSlidesLecture( String tenantId, String userId, CreateGoogleSlidesLectureRequest request);
- createContentItem · method · L25-L26 — ContentItemResponse createContentItem( String tenantId, String userId, CreateContentItemRequest request);
- updateContentItem · method · L28-L29 — ContentItemResponse updateContentItem( String tenantId, String contentItemId, String userId, UpdateContentItemRequest request);
- deleteContentItem · method · L31-L31 — DeletedResponse deleteContentItem(String tenantId, String contentItemId);
- createContentAsset · method · L33-L34 — ContentAssetResponse createContentAsset( String tenantId, String userId, CreateContentAssetRequest request);
- updateContentAsset · method · L36-L37 — ContentAssetResponse updateContentAsset( String tenantId, String contentAssetId, String userId, UpdateContentAssetRequest request);
- attachContentAsset · method · L39-L40 — ContentItemAssetResponse attachContentAsset( String tenantId, String contentItemId, String userId, AttachContentAssetRequest request);
- placeContentItem · method · L42-L43 — TopicContentItemResponse placeContentItem( String tenantId, String topicId, String userId, PlaceContentItemRequest request);
- removePlacement · method · L45-L45 — DeletedResponse removePlacement(String tenantId, String topicId, String placementId);
- reorderPlacements · method · L47-L48 — List<TopicContentItemResponse> reorderPlacements( String tenantId, String topicId, List<ReorderTopicContentItemRequest> requests);
