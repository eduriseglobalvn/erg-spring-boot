# src/main/java/com/erg/ergspringboot/learningcontent/persistence/TopicContentItemRepository.java

- TopicContentItemRepository · interface · L11-L52 — public interface TopicContentItemRepository extends JpaRepository<TopicContentItem, String>
- findByIdAndTenantIdAndTopicId · method · L13-L13 — Optional<TopicContentItem> findByIdAndTenantIdAndTopicId(String id, String tenantId, String topicId);
- countByTenantIdAndTopicId · method · L15-L15 — long countByTenantIdAndTopicId(String tenantId, String topicId);
- countByTenantIdAndTopicIdIn · method · L17-L17 — long countByTenantIdAndTopicIdIn(String tenantId, Collection<String> topicIds);
- countByTenantIdAndTopicIdInGrouped · method · L19-L26 — @Query(""" select placement.topicId as topicId, count(placement.id) as contentCount from TopicContentItem placement where placement.tenantId = :tenantId and placement.topicId in :topicIds group by placement.topicId """) List<TopicContentCountProjection> countByTenantIdAndTopicIdInGrouped(String tenantId, Collection<String> topicIds);
- findAllByTenantIdAndTopicIdAndIdIn · method · L28-L28 — List<TopicContentItem> findAllByTenantIdAndTopicIdAndIdIn(String tenantId, String topicId, Collection<String> ids);
- findAllByTenantIdAndTopicIdOrderBySortOrderAsc · method · L30-L30 — List<TopicContentItem> findAllByTenantIdAndTopicIdOrderBySortOrderAsc(String tenantId, String topicId);
- findAllByTenantIdAndTopicIdOrderBySortOrderAsc · method · L32-L33 — List<TopicContentItem> findAllByTenantIdAndTopicIdOrderBySortOrderAsc( String tenantId, String topicId, Pageable pageable);
- findAllByTenantIdAndTopicIdInOrderBySortOrderAsc · method · L35-L35 — List<TopicContentItem> findAllByTenantIdAndTopicIdInOrderBySortOrderAsc(String tenantId, Collection<String> topicIds);
- findAllByTenantIdAndContentItemIdIn · method · L37-L37 — List<TopicContentItem> findAllByTenantIdAndContentItemIdIn(String tenantId, Collection<String> contentItemIds);
- nextSortOrder · method · L39-L45 — @Query(""" select coalesce(max(placement.sortOrder), 0) + 1 from TopicContentItem placement where placement.tenantId = :tenantId and placement.topicId = :topicId """) Integer nextSortOrder(String tenantId, String topicId);
- TopicContentCountProjection · interface · L47-L51 — interface TopicContentCountProjection
- getTopicId · method · L48-L48 — String getTopicId();
- getContentCount · method · L50-L50 — long getContentCount();
