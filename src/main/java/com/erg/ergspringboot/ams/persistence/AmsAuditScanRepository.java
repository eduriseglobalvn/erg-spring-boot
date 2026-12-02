package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsAuditScanRepository extends JpaRepository<AmsAuditScan, String> {

    Optional<AmsAuditScan> findByRoundIdAndAssetCode(String roundId, String assetCode);

    List<AmsAuditScan> findByTenantIdAndRoundIdIn(String tenantId, Collection<String> roundIds);

    List<AmsAuditScan> findByTenantIdAndRoundId(String tenantId, String roundId);
}
