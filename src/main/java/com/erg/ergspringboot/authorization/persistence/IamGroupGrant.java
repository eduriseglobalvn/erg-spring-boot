package com.erg.ergspringboot.authorization.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A role given to a group in a scope; every member holds it like a direct assignment. */
@Entity
@Table(name = "iam_group_grants")
@Getter
@Setter
@NoArgsConstructor
public class IamGroupGrant extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, length = 36, updatable = false)
    private String tenantId;

    @Column(name = "group_id", nullable = false, length = 36, updatable = false)
    private String groupId;

    @Column(name = "role_id", nullable = false, length = 36, updatable = false)
    private String roleId;

    @Column(name = "scope_type", nullable = false, length = 32, updatable = false)
    private String scopeType;

    @Column(name = "scope_id", length = 36, updatable = false)
    private String scopeId;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "granted_by", nullable = false, length = 36, updatable = false)
    private String grantedBy;

    @Column(name = "grant_reason", length = 500)
    private String grantReason;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "revoked_by", length = 36)
    private String revokedBy;

    @Column(name = "revoke_reason", length = 500)
    private String revokeReason;
}
