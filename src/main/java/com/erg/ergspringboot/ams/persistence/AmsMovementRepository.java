package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsMovementRepository extends JpaRepository<AmsMovement, String> {

    Optional<AmsMovement> findByIdAndTenantId(String id, String tenantId);

    List<AmsMovement> findTop500ByTenantIdOrderByCreatedAtDesc(String tenantId);

    List<AmsMovement> findTop500ByTenantIdAndKindOrderByCreatedAtDesc(String tenantId, String kind);
}
