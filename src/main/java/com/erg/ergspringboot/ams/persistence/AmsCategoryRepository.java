package com.erg.ergspringboot.ams.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AmsCategoryRepository extends JpaRepository<AmsCategory, String> {

    List<AmsCategory> findByTenantIdOrderByCodeAsc(String tenantId);

    Optional<AmsCategory> findByIdAndTenantId(String id, String tenantId);

    /** First read of a tenant seeds the defaults; racing first reads are harmless. */
    @Modifying
    @Query(value = """
            insert into ams_categories (id, tenant_id, code, name, useful_life_months, created_at, updated_at)
            values (:id, :tenantId, :code, :name, :months, now(), now())
            on conflict (tenant_id, code) do nothing
            """, nativeQuery = true)
    int seed(@Param("id") String id, @Param("tenantId") String tenantId, @Param("code") String code,
            @Param("name") String name, @Param("months") int months);
}
