# src/main/java/com/erg/ergspringboot/users/persistence/organization/EducationUnitRepository.java

- EducationUnitRepository · interface · L13-L57 — public interface EducationUnitRepository extends JpaRepository<EducationUnit, String>
- findTop500ByOrderByNameAsc · method · L16-L16 — List<EducationUnit> findTop500ByOrderByNameAsc();
- findByTenantIdOrderByNameAsc · method · L18-L19 — @Cacheable(cacheNames = "organizationEducationUnitEntities", key = "#tenantId") List<EducationUnit> findByTenantIdOrderByNameAsc(String tenantId);
- findByTenantIdOrderByNameAsc · method · L21-L21 — List<EducationUnit> findByTenantIdOrderByNameAsc(String tenantId, Pageable pageable);
- findByTenantIdAndIdInOrderByNameAsc · method · L23-L24 — List<EducationUnit> findByTenantIdAndIdInOrderByNameAsc( String tenantId, Collection<String> ids, Pageable pageable);
- findPageByTenantIdOrderByNameAsc · method · L26-L26 — Page<EducationUnit> findPageByTenantIdOrderByNameAsc(String tenantId, Pageable pageable);
- findPageByTenantIdAndIdInOrderByNameAsc · method · L28-L29 — Page<EducationUnit> findPageByTenantIdAndIdInOrderByNameAsc( String tenantId, Collection<String> ids, Pageable pageable);
- findByIdAndTenantId · method · L31-L31 — Optional<EducationUnit> findByIdAndTenantId(String id, String tenantId);
- existsByTenantIdAndSlugIgnoreCase · method · L33-L33 — boolean existsByTenantIdAndSlugIgnoreCase(String tenantId, String slug);
- findDirectory · method · L35-L49 — @Query(value = """ select unit from EducationUnit unit where unit.tenantId = :tenantId and (:status is null or lower(unit.status) = :status) and (:search is null or lower(unit.name) like concat('%', :search, '%') or lower(unit.slug) like concat('%', :search, '%')) order by unit.name asc """, countQuery = """ select count(unit.id) from EducationUnit unit where unit.tenantId = :tenantId and (:status is null or lower(unit.status) = :status) and (:search is null or lower(unit.name) like concat('%', :search, '%') or lower(unit.slug) like concat('%', :search, '%')) """) Page<EducationUnit> findDirectory(String tenantId, String search, String status, Pageable pageable);
- findByIdInOrderByNameAsc · method · L51-L51 — List<EducationUnit> findByIdInOrderByNameAsc(Collection<String> ids);
- findByParentIdInOrderByNameAsc · method · L53-L53 — List<EducationUnit> findByParentIdInOrderByNameAsc(Collection<String> parentIds);
- findByTenantIdAndParentIdInOrderByNameAsc · method · L55-L56 — List<EducationUnit> findByTenantIdAndParentIdInOrderByNameAsc( String tenantId, Collection<String> parentIds, Pageable pageable);
