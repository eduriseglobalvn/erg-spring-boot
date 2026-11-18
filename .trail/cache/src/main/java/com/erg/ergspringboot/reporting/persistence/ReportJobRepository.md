# src/main/java/com/erg/ergspringboot/reporting/persistence/ReportJobRepository.java

- ReportJobRepository · interface · L11-L24 — public interface ReportJobRepository extends JpaRepository<ReportJob, String>
- findByIdAndTenantId · method · L12-L12 — Optional<ReportJob> findByIdAndTenantId(String id, String tenantId);
- findByTenantIdAndIdempotencyKey · method · L13-L13 — Optional<ReportJob> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);
- findDueForUpdate · method · L15-L23 — @Query(value = """ select * from report_jobs where (status = 'queued' and available_at <= :now) or (status = 'processing' and lease_until < :now) order by available_at asc, created_at asc for update skip locked limit :limit """, nativeQuery = true) List<ReportJob> findDueForUpdate(@Param("now") OffsetDateTime now, @Param("limit") int limit);
