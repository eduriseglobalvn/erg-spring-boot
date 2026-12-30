package com.erg.ergspringboot.timekeeping.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TkSchoolPunchRepository extends JpaRepository<TkSchoolPunch, String> {

    boolean existsByTenantIdAndSiteId(String tenantId, String siteId);

    Optional<TkSchoolPunch> findByTenantIdAndUserIdAndIdempotencyKey(String tenantId, String userId,
            String idempotencyKey);

    List<TkSchoolPunch> findByTenantIdAndUserIdAndWorkDate(String tenantId, String userId, LocalDate workDate);

    List<TkSchoolPunch> findByTenantIdAndWorkDate(String tenantId, LocalDate workDate);
}
