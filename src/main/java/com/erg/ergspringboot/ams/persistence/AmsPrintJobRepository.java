package com.erg.ergspringboot.ams.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsPrintJobRepository extends JpaRepository<AmsPrintJob, String> {

    Optional<AmsPrintJob> findByIdAndTenantId(String id, String tenantId);

    List<AmsPrintJob> findByTenantIdOrderByCreatedAtDesc(String tenantId);
}
