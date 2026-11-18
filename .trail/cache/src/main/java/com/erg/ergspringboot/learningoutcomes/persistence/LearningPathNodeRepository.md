# src/main/java/com/erg/ergspringboot/learningoutcomes/persistence/LearningPathNodeRepository.java

- LearningPathNodeRepository · interface · L8-L15 — public interface LearningPathNodeRepository extends JpaRepository<LearningPathNode, String>
- findByTenantIdAndId · method · L9-L9 — Optional<LearningPathNode> findByTenantIdAndId(String tenantId, String id);
- findAllByTenantIdAndPathIdOrderBySortOrderAsc · method · L10-L10 — List<LearningPathNode> findAllByTenantIdAndPathIdOrderBySortOrderAsc(String tenantId, String pathId);
- findTop100ByTenantIdAndPathIdOrderBySortOrderAsc · method · L11-L11 — List<LearningPathNode> findTop100ByTenantIdAndPathIdOrderBySortOrderAsc(String tenantId, String pathId);
- existsByTenantIdAndPathId · method · L12-L12 — boolean existsByTenantIdAndPathId(String tenantId, String pathId);
- countByTenantIdAndPathId · method · L13-L13 — long countByTenantIdAndPathId(String tenantId, String pathId);
- existsByTenantIdAndPathIdAndContentRefId · method · L14-L14 — boolean existsByTenantIdAndPathIdAndContentRefId(String tenantId, String pathId, String contentRefId);
