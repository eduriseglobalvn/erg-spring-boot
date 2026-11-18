# src/main/java/com/erg/ergspringboot/lcms/persistence/quiz/media/MediaAssetRepository.java

- MediaAssetRepository · interface · L7-L12 — public interface MediaAssetRepository extends JpaRepository<MediaAsset, String>
- findByTenantIdAndSha256 · method · L9-L9 — Optional<MediaAsset> findByTenantIdAndSha256(String tenantId, String sha256);
- findByIdAndTenantId · method · L11-L11 — Optional<MediaAsset> findByIdAndTenantId(String id, String tenantId);
