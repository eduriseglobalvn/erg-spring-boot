# src/main/java/com/erg/ergspringboot/learningcontent/persistence/ContentItemAssetRepository.java

- ContentItemAssetRepository · interface · L10-L25 — public interface ContentItemAssetRepository extends JpaRepository<ContentItemAsset, String>
- findByIdAndTenantIdAndContentItemId · method · L12-L12 — Optional<ContentItemAsset> findByIdAndTenantIdAndContentItemId(String id, String tenantId, String contentItemId);
- findAllByTenantIdAndContentItemId · method · L14-L14 — List<ContentItemAsset> findAllByTenantIdAndContentItemId(String tenantId, String contentItemId);
- findAllByTenantIdAndContentItemIdIn · method · L16-L16 — List<ContentItemAsset> findAllByTenantIdAndContentItemIdIn(String tenantId, List<String> contentItemIds);
- nextSortOrder · method · L18-L24 — @Query(""" select coalesce(max(link.sortOrder), 0) + 1 from ContentItemAsset link where link.tenantId = :tenantId and link.contentItemId = :contentItemId """) Integer nextSortOrder(@Param("tenantId") String tenantId, @Param("contentItemId") String contentItemId);
