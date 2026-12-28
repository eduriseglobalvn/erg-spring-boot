package com.erg.ergspringboot.timekeeping.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TkAuditLogRepository extends JpaRepository<TkAuditLog, String> {

    List<TkAuditLog> findByTenantIdAndTargetTypeAndTargetIdOrderByAtDesc(String tenantId, String targetType, String targetId);
}
