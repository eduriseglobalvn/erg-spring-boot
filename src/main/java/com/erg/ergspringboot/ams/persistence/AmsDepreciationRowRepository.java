package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsDepreciationRowRepository extends JpaRepository<AmsDepreciationRow, String> {

    List<AmsDepreciationRow> findByTenantIdAndPeriodIdOrderByAssetCodeAsc(String tenantId, String periodId);

    boolean existsByTenantIdAndAssetId(String tenantId, String assetId);
}
