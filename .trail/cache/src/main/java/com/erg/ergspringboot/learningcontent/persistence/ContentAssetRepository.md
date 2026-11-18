# src/main/java/com/erg/ergspringboot/learningcontent/persistence/ContentAssetRepository.java

- ContentAssetRepository · interface · L9-L14 — public interface ContentAssetRepository extends JpaRepository<ContentAsset, String>
- findByIdAndTenantId · method · L11-L11 — Optional<ContentAsset> findByIdAndTenantId(String id, String tenantId);
- findAllByTenantIdAndIdIn · method · L13-L13 — List<ContentAsset> findAllByTenantIdAndIdIn(String tenantId, Collection<String> ids);
