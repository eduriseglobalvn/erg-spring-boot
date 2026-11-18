# src/main/java/com/erg/ergspringboot/calendar/persistence/CalendarBatchRepository.java

- CalendarBatchRepository · interface · L11-L38 — public interface CalendarBatchRepository extends JpaRepository<CalendarBatch, String>
- findByTenantIdAndIdempotencyKey · method · L13-L13 — Optional<CalendarBatch> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);
- findByTenantIdAndId · method · L15-L15 — Optional<CalendarBatch> findByTenantIdAndId(String tenantId, String id);
- findTeachingScheduleBatchPage · method · L17-L37 — @Query( value = """ select batch from CalendarBatch batch where batch.tenantId = :tenantId and (:schoolId is null or batch.schoolId = :schoolId) and (:status is null or upper(batch.status) = :status) """, countQuery = """ select count(batch.id) from CalendarBatch batch where batch.tenantId = :tenantId and (:schoolId is null or batch.schoolId = :schoolId) and (:status is null or upper(batch.status) = :status) """ ) Page<CalendarBatch> findTeachingScheduleBatchPage( @Param("tenantId") String tenantId, @Param("schoolId") String schoolId, @Param("status") String status, Pageable pageable);
