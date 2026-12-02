package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsDepreciationPeriodRepository extends JpaRepository<AmsDepreciationPeriod, String> {

    Optional<AmsDepreciationPeriod> findByTenantIdAndPeriod(String tenantId, String period);
}
