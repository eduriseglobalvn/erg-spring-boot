package com.erg.ergspringboot.users.persistence.auth;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthDeviceApprovalRepository extends JpaRepository<AuthDeviceApproval, String> {

    Optional<AuthDeviceApproval> findByTenantIdAndUserIdAndDeviceId(String tenantId, String userId, String deviceId);

    List<AuthDeviceApproval> findByTenantIdAndUserIdOrderByCreatedAtDesc(String tenantId, String userId);
}
