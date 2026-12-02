package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsMinutesRepository extends JpaRepository<AmsMinutes, String> {

    List<AmsMinutes> findTop500ByTenantIdOrderByCreatedAtDesc(String tenantId);

    Optional<AmsMinutes> findByTenantIdAndMovementId(String tenantId, String movementId);

    List<AmsMinutes> findByTenantIdAndMovementIdIn(String tenantId, Collection<String> movementIds);
}
