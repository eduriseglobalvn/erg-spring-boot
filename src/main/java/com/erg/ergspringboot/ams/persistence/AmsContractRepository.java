package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsContractRepository extends JpaRepository<AmsContract, String> {

    Optional<AmsContract> findByIdAndTenantId(String id, String tenantId);

    List<AmsContract> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    List<AmsContract> findByTenantIdOrderByStartDateDescCodeDesc(String tenantId);

    long countByTenantIdAndSchoolId(String tenantId, String schoolId);

    Optional<AmsContract> findFirstByTenantIdAndSchoolIdAndKindAndStartDate(
            String tenantId, String schoolId, String kind, java.time.LocalDate startDate);
}
