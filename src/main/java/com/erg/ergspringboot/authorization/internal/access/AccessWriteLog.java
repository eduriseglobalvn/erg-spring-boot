package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.audit.AuditOperations;
import com.erg.ergspringboot.audit.AuditOutcome;
import com.erg.ergspringboot.audit.AuditRecord;
import com.erg.ergspringboot.authorization.internal.audit.AuthorizationMutationAuditService;
import com.erg.ergspringboot.users.RoleAssignmentAudit.UserRef;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What every access-console write does besides its own rows: queue behind the tenant's other access writes, bump the
 * authorization version of the people it reaches, and leave an audit record with the state before and after.
 */
@Component
class AccessWriteLog {

    private final AuthorizationMutationAuditService users;
    private final AuditOperations audit;
    private final JdbcTemplate jdbc;

    AccessWriteLog(AuthorizationMutationAuditService users, AuditOperations audit, JdbcTemplate jdbc) {
        this.users = users;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    /**
     * One access write at a time per tenant, until the transaction ends. The rules compare against other rows (last
     * admin, duplicate grant, role still in use, version), which two parallel writes could both pass.
     */
    void lock(String tenantId) {
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", row -> { }, "iam:" + tenantId);
    }

    void record(AccessCaller caller, String action, String resourceType, String resourceId, Map<String, Object> details,
            Collection<String> affectedUserIds, String roleId) {
        users.authorizationChanged(affectedUserIds.stream().map(id -> new UserRef(id, caller.tenantId())).toList(),
                roleId, action, caller.audit());
        audit.record(new AuditRecord(caller.tenantId(), caller.userId(), "TENANT", caller.tenantId(), action, resourceType,
                resourceId, AuditOutcome.SUCCESS, caller.audit().requestId(), caller.audit().requestId(), null, details,
                "iam:" + UUID.randomUUID(), OffsetDateTime.now(), null));
    }
}
