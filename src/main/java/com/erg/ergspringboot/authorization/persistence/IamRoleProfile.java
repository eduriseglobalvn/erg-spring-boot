package com.erg.ergspringboot.authorization.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** What a tenant adds to a row of {@code roles}: a custom role it owns, or the version of a built-in role it switched. */
@Entity
@Table(name = "iam_role_profiles")
@Getter
@Setter
@NoArgsConstructor
public class IamRoleProfile extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, length = 36, updatable = false)
    private String tenantId;

    @Column(name = "role_id", nullable = false, length = 36, updatable = false)
    private String roleId;

    @Column(name = "kind", nullable = false, length = 16, updatable = false)
    private String kind;

    @Column(name = "label", length = 120)
    private String label;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "scope_types", length = 64)
    private String scopeTypes;

    @Column(name = "based_on", length = 36)
    private String basedOn;

    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_by", nullable = false, length = 36, updatable = false)
    private String createdBy;

    @Column(name = "updated_by", nullable = false, length = 36)
    private String updatedBy;
}
