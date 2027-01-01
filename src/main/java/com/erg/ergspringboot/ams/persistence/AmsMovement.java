package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_movements")
public class AmsMovement extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "school_id")
    private String schoolId;

    @Column(name = "room_id")
    private String roomId;

    @Column(name = "contract_id")
    private String contractId;

    @Column(name = "to_name")
    private String toName;

    @Column(name = "to_user_id")
    private String toUserId;

    @Column(name = "from_label", nullable = false)
    private String fromLabel;

    @Column(name = "to_label", nullable = false)
    private String toLabel;

    @Column(name = "note")
    private String note;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_by_name", nullable = false)
    private String createdByName;

    @Column(name = "signed_at")
    private OffsetDateTime signedAt;

    @Column(name = "signer_name")
    private String signerName;

    @Column(name = "signature_key")
    private String signatureKey;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
