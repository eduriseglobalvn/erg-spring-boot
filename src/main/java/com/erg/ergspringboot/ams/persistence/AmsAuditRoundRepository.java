package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsAuditRoundRepository extends JpaRepository<AmsAuditRound, String> {

    Optional<AmsAuditRound> findByIdAndTenantId(String id, String tenantId);

    List<AmsAuditRound> findByTenantIdOrderByDueDateDescCodeDesc(String tenantId);
}
