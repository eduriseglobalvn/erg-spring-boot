package com.erg.ergspringboot.ams.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ams_depreciation_periods")
public class AmsDepreciationPeriod extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "period", nullable = false)
    private String period;

    @Column(name = "total_cost", nullable = false)
    private Long totalCost;

    @Column(name = "accumulated", nullable = false)
    private Long accumulated;

    @Column(name = "book_value", nullable = false)
    private Long bookValue;

    @Column(name = "this_month", nullable = false)
    private Long thisMonth;

    @Column(name = "closed_by")
    private String closedBy;

    @Column(name = "closed_at", nullable = false)
    private OffsetDateTime closedAt;
}
