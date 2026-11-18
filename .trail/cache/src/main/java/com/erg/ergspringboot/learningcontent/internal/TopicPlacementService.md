# src/main/java/com/erg/ergspringboot/learningcontent/internal/TopicPlacementService.java

- TopicPlacementService · class · L26-L114 — final class TopicPlacementService
- TopicPlacementService · method · L34-L42 — TopicPlacementService( ContentItemRepository contentItemRepository, TopicContentItemRepository topicContentItemRepository, CurriculumTopicLookupRepository curriculumTopicLookupRepository )
- place · method · L44-L70 — TopicContentItem place(String tenantId, String topicId, String userId, PlaceContentItemRequest request)
- remove · method · L72-L80 — void remove(String tenantId, String topicId, String placementId)
- reorder · method · L82-L113 — List<TopicContentItem> reorder(String tenantId, String topicId, List<ReorderTopicContentItemRequest> requests)
