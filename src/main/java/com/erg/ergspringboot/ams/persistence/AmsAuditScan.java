package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_audit_scans")
public class AmsAuditScan extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "round_id", nullable = false)
    private String roundId;

    @Column(name = "room_id")
    private String roomId;

    @Column(name = "asset_code", nullable = false)
    private String assetCode;

    @Column(name = "asset_id")
    private String assetId;

    @Column(name = "outcome", nullable = false)
    private String outcome;

    @Column(name = "scanned_by")
    private String scannedBy;
}
