# src/main/java/com/erg/ergspringboot/calendar/persistence/CalendarConflictRepository.java

- CalendarConflictRepository · interface · L7-L14 — public interface CalendarConflictRepository extends JpaRepository<CalendarConflict, String>
- findByTenantIdAndBatchId · method · L9-L9 — List<CalendarConflict> findByTenantIdAndBatchId(String tenantId, String batchId);
- findByTenantIdAndBatchIdAndResolved · method · L11-L11 — List<CalendarConflict> findByTenantIdAndBatchIdAndResolved(String tenantId, String batchId, boolean resolved);
- deleteByTenantIdAndBatchId · method · L13-L13 — void deleteByTenantIdAndBatchId(String tenantId, String batchId);
