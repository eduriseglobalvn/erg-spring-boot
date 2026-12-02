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
@Table(name = "ams_lot_lines")
public class AmsLotLine extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "lot_id", nullable = false)
    private String lotId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(name = "category_id", nullable = false)
    private String categoryId;

    @Column(name = "model", nullable = false)
    private String model;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "unit_cost")
    private Long unitCost;

    @Column(name = "warranty_months", nullable = false)
    private Integer warrantyMonths;
}
