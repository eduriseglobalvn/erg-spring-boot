# src/main/java/com/erg/ergspringboot/lms/persistence/AttemptExpiryRepository.java

- AttemptExpiryRepository · interface · L10-L36 — public interface AttemptExpiryRepository extends Repository<Attempt, String>
- ExpiredAttemptRef · interface · L12-L16 — interface ExpiredAttemptRef
- getTenantId · method · L13-L13 — String getTenantId();
- getId · method · L15-L15 — String getId();
- findExpiredCandidates · method · L24-L35 — @Query(value = """ select a.tenant_id as tenantId, a.id as id from lms_attempts a join lms_assignments s on s.tenant_id = a.tenant_id and s.id = a.assignment_id where lower(a.status) = 'in_progress' and ((s.due_at is not null and s.due_at < :cutoff) or (s.max_duration_minutes > 0 and a.started_at is not null and a.started_at + make_interval(mins => s.max_duration_minutes) < :cutoff)) order by a.started_at limit :limit """, nativeQuery = true) List<ExpiredAttemptRef> findExpiredCandidates(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);
