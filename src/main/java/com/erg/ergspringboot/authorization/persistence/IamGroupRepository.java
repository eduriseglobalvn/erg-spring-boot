package com.erg.ergspringboot.authorization.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamGroupRepository extends JpaRepository<IamGroup, String> {

    List<IamGroup> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<IamGroup> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    boolean existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(String tenantId, String name);
}
