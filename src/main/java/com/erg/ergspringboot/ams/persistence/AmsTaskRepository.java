package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsTaskRepository extends JpaRepository<AmsTask, String> {

    Optional<AmsTask> findByIdAndTenantId(String id, String tenantId);

    Optional<AmsTask> findByTenantIdAndKindAndRefId(String tenantId, String kind, String refId);

    List<AmsTask> findTop500ByTenantIdOrderByStatusDescDueAtAscCreatedAtDesc(String tenantId);
}
