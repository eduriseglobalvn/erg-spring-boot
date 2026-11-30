package com.erg.ergspringboot.ams.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsCaptureRowRepository extends JpaRepository<AmsCaptureRow, String> {

    List<AmsCaptureRow> findByTenantIdAndSessionIdOrderByHostNameAsc(String tenantId, String sessionId);

    Optional<AmsCaptureRow> findByTenantIdAndSessionIdAndHostName(String tenantId, String sessionId, String hostName);
}
