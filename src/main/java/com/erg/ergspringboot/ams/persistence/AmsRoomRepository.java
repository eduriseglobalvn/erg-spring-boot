package com.erg.ergspringboot.ams.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsRoomRepository extends JpaRepository<AmsRoom, String> {

    Optional<AmsRoom> findByIdAndTenantId(String id, String tenantId);

    List<AmsRoom> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);

    List<AmsRoom> findByTenantIdAndSchoolIdOrderByNameAsc(String tenantId, String schoolId);

    List<AmsRoom> findByTenantIdOrderByNameAsc(String tenantId);

    boolean existsByTenantIdAndSchoolIdAndNameIgnoreCase(String tenantId, String schoolId, String name);
}
