package com.erg.ergspringboot.authorization.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One account in one group. */
@Entity
@Table(name = "iam_group_members")
@Getter
@Setter
@NoArgsConstructor
public class IamGroupMember extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, length = 36, updatable = false)
    private String tenantId;

    @Column(name = "group_id", nullable = false, length = 36, updatable = false)
    private String groupId;

    @Column(name = "user_id", nullable = false, length = 36, updatable = false)
    private String userId;

    @Column(name = "added_by", nullable = false, length = 36, updatable = false)
    private String addedBy;
}
