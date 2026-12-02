package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsSheetLinkRepository extends JpaRepository<AmsSheetLink, String> {

    Optional<AmsSheetLink> findByIdAndTenantId(String id, String tenantId);

    List<AmsSheetLink> findByTenantIdOrderByTitleAsc(String tenantId);
}
