package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_assets")
public class AmsAsset extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "qr_token", nullable = false)
    private String qrToken;

    @Column(name = "category_id", nullable = false)
    private String categoryId;

    @Column(name = "model", nullable = false)
    private String model;

    @Column(name = "serial")
    private String serial;

    @Column(name = "board_uuid")
    private String boardUuid;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "ownership", nullable = false)
    private String ownership;

    @Column(name = "school_id")
    private String schoolId;

    @Column(name = "room_id")
    private String roomId;

    @Column(name = "seat_no")
    private Integer seatNo;

    @Column(name = "contract_id")
    private String contractId;

    @Column(name = "lot_id")
    private String lotId;

    @Column(name = "owner_user_name")
    private String ownerUserName;

    /** The staff account behind {@link #ownerUserName}, when the holder was picked from the accounts. */
    @Column(name = "owner_user_id")
    private String ownerUserId;

    @Column(name = "purchase_date")
    private LocalDate purchaseDate;

    @Column(name = "acceptance_date")
    private LocalDate acceptanceDate;

    @Column(name = "cost")
    private Long cost;

    @Column(name = "depreciation_months")
    private Integer depreciationMonths;

    @Column(name = "warranty_until")
    private LocalDate warrantyUntil;

    /** The day the asset left the books: lost, retired or sold. Null while it is still ours. */
    @Column(name = "disposed_on")
    private LocalDate disposedOn;

    @Column(name = "label_state", nullable = false)
    private String labelState;

    @Column(name = "note")
    private String note;

    @Column(name = "created_by")
    private String createdBy;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
