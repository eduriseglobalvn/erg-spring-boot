package com.erg.ergspringboot.authorization.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The reason typed when a direct grant ({@code user_role_assignments}) was given. */
@Entity
@Table(name = "iam_grant_notes")
@Getter
@Setter
@NoArgsConstructor
public class IamGrantNote extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, length = 36, updatable = false)
    private String tenantId;

    @Column(name = "assignment_id", nullable = false, length = 36, updatable = false)
    private String assignmentId;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;
}
