# src/main/java/com/erg/ergspringboot/lms/persistence/StudentGroupRepository.java

- StudentGroupRepository · interface · L10-L50 — public interface StudentGroupRepository extends JpaRepository<StudentGroup, String>
- findByTenantIdOrderByCreatedAtDesc · method · L12-L12 — List<StudentGroup> findByTenantIdOrderByCreatedAtDesc(String tenantId);
- findByTenantIdOrderByCreatedAtDesc · method · L13-L13 — List<StudentGroup> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);
- findByTenantIdAndClassIdOrderByCreatedAtDesc · method · L15-L15 — List<StudentGroup> findByTenantIdAndClassIdOrderByCreatedAtDesc(String tenantId, String classId);
- findByTenantIdAndClassIdOrderByCreatedAtDesc · method · L16-L16 — List<StudentGroup> findByTenantIdAndClassIdOrderByCreatedAtDesc(String tenantId, String classId, Pageable pageable);
- findByTenantIdAndClassIdInOrderByCreatedAtDesc · method · L18-L18 — List<StudentGroup> findByTenantIdAndClassIdInOrderByCreatedAtDesc(String tenantId, java.util.Collection<String> classIds);
- findByTenantIdAndClassIdInOrderByCreatedAtDesc · method · L19-L19 — List<StudentGroup> findByTenantIdAndClassIdInOrderByCreatedAtDesc(String tenantId, java.util.Collection<String> classIds, Pageable pageable);
- findByTenantIdAndOwnerUserIdOrderByCreatedAtDesc · method · L21-L21 — List<StudentGroup> findByTenantIdAndOwnerUserIdOrderByCreatedAtDesc(String tenantId, String ownerUserId);
- findByTenantIdAndOwnerUserIdOrderByCreatedAtDesc · method · L22-L22 — List<StudentGroup> findByTenantIdAndOwnerUserIdOrderByCreatedAtDesc(String tenantId, String ownerUserId, Pageable pageable);
- findByTenantIdAndOwnerUserIdOrClassIdInOrderByCreatedAtDesc · method · L24-L34 — @Query(""" select group from StudentGroup group where group.tenantId = :tenantId and (group.ownerUserId = :ownerUserId or group.classId in :classIds) order by group.createdAt desc """) List<StudentGroup> findByTenantIdAndOwnerUserIdOrClassIdInOrderByCreatedAtDesc( @Param("tenantId") String tenantId, @Param("ownerUserId") String ownerUserId, @Param("classIds") java.util.Collection<String> classIds );
- findByTenantIdAndOwnerUserIdOrClassIdInOrderByCreatedAtDesc · method · L36-L47 — @Query(""" select group from StudentGroup group where group.tenantId = :tenantId and (group.ownerUserId = :ownerUserId or group.classId in :classIds) order by group.createdAt desc """) List<StudentGroup> findByTenantIdAndOwnerUserIdOrClassIdInOrderByCreatedAtDesc( @Param("tenantId") String tenantId, @Param("ownerUserId") String ownerUserId, @Param("classIds") java.util.Collection<String> classIds, Pageable pageable );
- findByIdAndTenantId · method · L49-L49 — Optional<StudentGroup> findByIdAndTenantId(String id, String tenantId);
