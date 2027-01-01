package com.erg.ergspringboot.audit.persistence;

import com.erg.ergspringboot.audit.AuditOutcome;
import com.erg.ergspringboot.audit.persistence.AuditEvent;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditEventRepository extends JpaRepository<AuditEvent, String> {
    Optional<AuditEvent> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);

    Optional<AuditEvent> findTopByTenantIdOrderByOccurredAtDescIdDesc(String tenantId);

    /** [day in Vietnam time, events, denied events] since {@code from}; days without an event have no row. */
    @Query(value = """
            select to_char(occurred_at at time zone 'Asia/Ho_Chi_Minh', 'YYYY-MM-DD') as day, count(*),
                   count(*) filter (where outcome = 'DENIED')
            from audit_events where tenant_id = :tenantId and occurred_at >= :from group by 1 order by 1
            """, nativeQuery = true)
    List<Object[]> countByDay(@Param("tenantId") String tenantId, @Param("from") OffsetDateTime from);

    /** {@code from}/{@code to} must be non-null: a null Instant binds untyped and Postgres rejects {@code ? is null} (42P18). */
    String SEARCH_FILTER = """
            where e.tenantId = :tenantId
              and e.occurredAt >= :from
              and e.occurredAt <= :to
              and (cast(:actorId as string) is null or e.actorId = cast(:actorId as string))
              and (cast(:resourceType as string) is null or e.resourceType = cast(:resourceType as string))
              and (cast(:resourceId as string) is null or e.resourceId = cast(:resourceId as string))
              and (:outcome is null or e.outcome = :outcome)
              and (:allScopes = true
                   or e.scopeType is null
                   or e.scopeType = 'TENANT'
                   or (e.scopeType = 'EDUCATION_UNIT' and e.scopeId in :educationUnitIds)
                   or (e.scopeType = 'CLASS' and e.scopeId in :classIds))
            """;

    /** A Slice: the page query never counts; the total comes from {@link #countSearch} only when more rows exist. */
    @Query("select e from AuditEvent e " + SEARCH_FILTER + " order by e.occurredAt desc, e.id desc")
    Slice<AuditEvent> search(
            @Param("tenantId") String tenantId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("actorId") String actorId,
            @Param("resourceType") String resourceType,
            @Param("resourceId") String resourceId,
            @Param("outcome") AuditOutcome outcome,
            @Param("allScopes") boolean allScopes,
            @Param("educationUnitIds") List<String> educationUnitIds,
            @Param("classIds") List<String> classIds,
            Pageable pageable);

    @Query("select count(e) from AuditEvent e " + SEARCH_FILTER)
    long countSearch(
            @Param("tenantId") String tenantId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("actorId") String actorId,
            @Param("resourceType") String resourceType,
            @Param("resourceId") String resourceId,
            @Param("outcome") AuditOutcome outcome,
            @Param("allScopes") boolean allScopes,
            @Param("educationUnitIds") List<String> educationUnitIds,
            @Param("classIds") List<String> classIds);

    @Modifying
    @Query(value = """
            delete from audit_events
             where ctid in (
                 select ctid from audit_events
                  where retention_until < :cutoff
                    and legal_hold = false
                  order by retention_until asc, id asc
                  limit :limit
             )
            """, nativeQuery = true)
    int deleteExpired(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);

    /** The only permitted mutation (V121 trigger): toggling legal_hold within the caller's tenant. */
    @Modifying
    @Query(value = """
            update audit_events
               set legal_hold = :legalHold, updated_at = now()
             where tenant_id = :tenantId and id = :id
            """, nativeQuery = true)
    int updateLegalHold(@Param("tenantId") String tenantId, @Param("id") String id,
            @Param("legalHold") boolean legalHold);
}
