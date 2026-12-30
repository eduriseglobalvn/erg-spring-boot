package com.erg.ergspringboot.timekeeping.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TkAuditLogRepository extends JpaRepository<TkAuditLog, String> {

    List<TkAuditLog> findByTenantIdAndTargetTypeAndTargetIdOrderByAtDesc(String tenantId, String targetType, String targetId);

    List<TkAuditLog> findByTenantIdAndTargetTypeAndTargetIdInAndAtGreaterThanEqualAndAtLessThanOrderByAtDesc(
            String tenantId, String targetType, Collection<String> targetIds, Instant from, Instant to);
}
