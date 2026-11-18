# src/main/java/com/erg/ergspringboot/learningcontent/internal/ContentAssetCommands.java

- ContentAssetCommands · class · L29-L161 — final class ContentAssetCommands
- ContentAssetCommands · method · L39-L49 — ContentAssetCommands( ContentItemRepository contentItemRepository, ContentAssetRepository contentAssetRepository, ContentItemAssetRepository contentItemAssetRepository, LearningContentSupport.SyncReceipts receipts )
- create · method · L51-L70 — ContentAsset create(String tenantId, String userId, CreateContentAssetRequest request)
- update · method · L72-L129 — ContentAsset update(String tenantId, String contentAssetId, String userId, UpdateContentAssetRequest request)
- attach · method · L131-L156 — ContentItemAsset attach(String tenantId, String contentItemId, String userId, AttachContentAssetRequest request)
- version · method · L158-L160 — private long version(ContentAsset asset)
