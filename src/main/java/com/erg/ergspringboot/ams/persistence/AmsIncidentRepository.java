package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsIncidentRepository extends JpaRepository<AmsIncident, String> {

    Optional<AmsIncident> findByIdAndTenantId(String id, String tenantId);

    List<AmsIncident> findTop500ByTenantIdOrderByReportedAtDesc(String tenantId);

    List<AmsIncident> findTop500ByTenantIdAndStatusOrderByReportedAtDesc(String tenantId, String status);

    Optional<AmsIncident> findFirstByTenantIdAndAssetIdAndTitleIgnoreCaseAndStatusNot(
            String tenantId, String assetId, String title, String status);

    long countByTenantIdAndStatusNot(String tenantId, String status);

    List<AmsIncident> findByTenantIdAndStatusNot(String tenantId, String status);

    List<AmsIncident> findByTenantIdAndRepairCostIsNotNull(String tenantId);

    List<AmsIncident> findByTenantIdAndAssetIdAndStatusIn(String tenantId, String assetId, Collection<String> statuses);
}
