package com.erg.ergspringboot.ams.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AmsCodeCounterRepository extends JpaRepository<AmsCodeCounter, String> {

    /** Reserves {@code n} consecutive numbers atomically (concurrent callers serialise on the row); returns the last. */
    @Query(value = """
            insert into ams_code_counters (id, tenant_id, kind, scope, last_value, created_at, updated_at)
            values (:id, :tenantId, :kind, :scope, :n, now(), now())
            on conflict (tenant_id, kind, scope)
            do update set last_value = ams_code_counters.last_value + :n, updated_at = now()
            returning last_value
            """, nativeQuery = true)
    long reserve(@Param("id") String id, @Param("tenantId") String tenantId, @Param("kind") String kind,
            @Param("scope") String scope, @Param("n") long n);
}
