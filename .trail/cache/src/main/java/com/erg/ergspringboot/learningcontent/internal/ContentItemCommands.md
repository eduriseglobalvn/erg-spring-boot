# src/main/java/com/erg/ergspringboot/learningcontent/internal/ContentItemCommands.java

- ContentItemCommands · class · L38-L271 — final class ContentItemCommands
- ContentItemCommands · method · L49-L61 — ContentItemCommands( ContentItemRepository contentItemRepository, ContentAssetRepository contentAssetRepository, ContentItemAssetRepository contentItemAssetRepository, TopicContentItemRepository topicContentItemRepository, LearningContentSupport.SyncReceipts receipts )
- list · method · L63-L128 — ContentItemListResponse list(String tenantId, String topicId, Integer limit)
- create · method · L130-L145 — ContentItem create(String tenantId, String userId, CreateContentItemRequest request)
- update · method · L147-L187 — ContentItem update(String tenantId, String contentItemId, String userId, UpdateContentItemRequest request)
- delete · method · L189-L207 — void delete(String tenantId, String contentItemId)
- version · method · L209-L211 — private long version(ContentItem item)
- toContentItemResponse · method · L213-L239 — private ContentItemResponse toContentItemResponse( ContentItem item, List<ContentItemAsset> links, Map<String, ContentAsset> assetsById, List<TopicContentItem> placements )
- toContentAssetResponse · method · L241-L260 — private ContentAssetResponse toContentAssetResponse(ContentItemAsset link, ContentAsset asset)
- toPlacementResponse · method · L262-L270 — private TopicContentPlacementResponse toPlacementResponse(TopicContentItem placement)
