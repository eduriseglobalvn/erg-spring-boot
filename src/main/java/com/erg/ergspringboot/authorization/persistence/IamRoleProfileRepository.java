package com.erg.ergspringboot.authorization.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamRoleProfileRepository extends JpaRepository<IamRoleProfile, String> {

    Optional<IamRoleProfile> findByTenantIdAndRoleId(String tenantId, String roleId);

    List<IamRoleProfile> findByTenantIdOrderByCreatedAtAsc(String tenantId);

    boolean existsByTenantIdAndKindAndLabelIgnoreCase(String tenantId, String kind, String label);
}
