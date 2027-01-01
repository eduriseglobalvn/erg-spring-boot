package com.erg.ergspringboot.authorization.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamRoleAdjustmentRepository extends JpaRepository<IamRoleAdjustment, String> {

    List<IamRoleAdjustment> findByTenantId(String tenantId);

    List<IamRoleAdjustment> findByTenantIdAndRoleId(String tenantId, String roleId);
}
