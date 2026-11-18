# src/main/java/com/erg/ergspringboot/learningcontent/internal/LearningContentPortAdapter.java

- LearningContentPortAdapter · class · L24-L120 — @Primary @Service public class LearningContentPortAdapter implements LearningContentPort
- LearningContentPortAdapter · method · L30-L32 — public LearningContentPortAdapter(LearningContentService service)
- createGoogleSlidesLecture · method · L34-L40 — @Override public GoogleSlidesLectureResponse createGoogleSlidesLecture( String tenantId, String userId, CreateGoogleSlidesLectureRequest request)
- createContentItem · method · L42-L48 — @Override public ContentItemResponse createContentItem( String tenantId, String userId, CreateContentItemRequest request)
- updateContentItem · method · L50-L58 — @Override public ContentItemResponse updateContentItem( String tenantId, String contentItemId, String userId, UpdateContentItemRequest request)
- deleteContentItem · method · L60-L64 — @Override public DeletedResponse deleteContentItem(String tenantId, String contentItemId)
- createContentAsset · method · L66-L73 — @Override public ContentAssetResponse createContentAsset( String tenantId, String userId, CreateContentAssetRequest request)
- updateContentAsset · method · L75-L84 — @Override public ContentAssetResponse updateContentAsset( String tenantId, String contentAssetId, String userId, UpdateContentAssetRequest request)
- attachContentAsset · method · L86-L93 — @Override public ContentItemAssetResponse attachContentAsset( String tenantId, String contentItemId, String userId, AttachContentAssetRequest request)
- placeContentItem · method · L95-L102 — @Override public TopicContentItemResponse placeContentItem( String tenantId, String topicId, String userId, PlaceContentItemRequest request)
- removePlacement · method · L104-L108 — @Override public DeletedResponse removePlacement(String tenantId, String topicId, String placementId)
- reorderPlacements · method · L110-L119 — @Override public List<TopicContentItemResponse> reorderPlacements( String tenantId, String topicId, List<ReorderTopicContentItemRequest> requests)
