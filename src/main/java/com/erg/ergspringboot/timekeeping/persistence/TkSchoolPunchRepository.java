package com.erg.ergspringboot.timekeeping.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TkSchoolPunchRepository extends JpaRepository<TkSchoolPunch, String> {

    boolean existsByTenantIdAndSiteId(String tenantId, String siteId);
}
