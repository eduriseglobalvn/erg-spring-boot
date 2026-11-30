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
@Table(name = "ams_depreciation_rows")
public class AmsDepreciationRow extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "period_id", nullable = false)
    private String periodId;

    @Column(name = "asset_id", nullable = false)
    private String assetId;

    @Column(name = "asset_code", nullable = false)
    private String assetCode;

    @Column(name = "category_name")
    private String categoryName;

    @Column(name = "school_name")
    private String schoolName;

    @Column(name = "cost", nullable = false)
    private Long cost;

    @Column(name = "monthly", nullable = false)
    private Long monthly;

    @Column(name = "accumulated", nullable = false)
    private Long accumulated;

    @Column(name = "book_value", nullable = false)
    private Long bookValue;
}
