package com.erg.ergspringboot.users.persistence.auth;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** A student's extra device past the device limit: PENDING after a refused login, APPROVED by the class teacher. */
@Entity
@Table(name = "auth_device_approvals")
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
public class AuthDeviceApproval extends BaseEntity {
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";

    private String tenantId;
    private String userId;
    private String deviceId;
    private String deviceName;
    private String status;
    private String decidedBy;
}
