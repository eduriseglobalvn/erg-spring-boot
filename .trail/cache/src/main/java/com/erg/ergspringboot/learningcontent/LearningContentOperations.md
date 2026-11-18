# src/main/java/com/erg/ergspringboot/learningcontent/LearningContentOperations.java

- LearningContentOperations · class · L21-L77 — @Service public class LearningContentOperations
- LearningContentOperations · method · L26-L28 — public LearningContentOperations(LearningContentPort operations)
- createGoogleSlidesLecture · method · L30-L33 — public GoogleSlidesLectureResponse createGoogleSlidesLecture( String tenantId, String userId, CreateGoogleSlidesLectureRequest request)
- createContentItem · method · L35-L38 — public ContentItemResponse createContentItem( String tenantId, String userId, CreateContentItemRequest request)
- updateContentItem · method · L40-L43 — public ContentItemResponse updateContentItem( String tenantId, String contentItemId, String userId, UpdateContentItemRequest request)
- deleteContentItem · method · L45-L47 — public DeletedResponse deleteContentItem(String tenantId, String contentItemId)
- createContentAsset · method · L49-L52 — public ContentAssetResponse createContentAsset( String tenantId, String userId, CreateContentAssetRequest request)
- updateContentAsset · method · L54-L57 — public ContentAssetResponse updateContentAsset( String tenantId, String contentAssetId, String userId, UpdateContentAssetRequest request)
- attachContentAsset · method · L59-L62 — public ContentItemAssetResponse attachContentAsset( String tenantId, String contentItemId, String userId, AttachContentAssetRequest request)
- placeContentItem · method · L64-L67 — public TopicContentItemResponse placeContentItem( String tenantId, String topicId, String userId, PlaceContentItemRequest request)
- removePlacement · method · L69-L71 — public DeletedResponse removePlacement(String tenantId, String topicId, String placementId)
- reorderPlacements · method · L73-L76 — public List<TopicContentItemResponse> reorderPlacements( String tenantId, String topicId, List<ReorderTopicContentItemRequest> requests)
