package com.erg.ergspringboot.authorization.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One permission a tenant added to (GRANT) or took from (REVOKE) a built-in role. */
@Entity
@Table(name = "iam_role_adjustments")
@Getter
@Setter
@NoArgsConstructor
public class IamRoleAdjustment extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, length = 36, updatable = false)
    private String tenantId;

    @Column(name = "role_id", nullable = false, length = 36, updatable = false)
    private String roleId;

    @Column(name = "permission", nullable = false, length = 120, updatable = false)
    private String permission;

    @Column(name = "effect", nullable = false, length = 8)
    private String effect;

    @Column(name = "updated_by", nullable = false, length = 36)
    private String updatedBy;
}
