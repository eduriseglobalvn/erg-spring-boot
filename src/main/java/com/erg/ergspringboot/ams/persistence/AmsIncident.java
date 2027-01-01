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
@Table(name = "ams_incidents")
public class AmsIncident extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "asset_id", nullable = false)
    private String assetId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "severity", nullable = false)
    private String severity;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "source", nullable = false)
    private String source;

    @Column(name = "reported_at", nullable = false)
    private OffsetDateTime reportedAt;

    @Column(name = "reporter_id")
    private String reporterId;

    @Column(name = "reporter_name", nullable = false)
    private String reporterName;

    @Column(name = "assignee_name")
    private String assigneeName;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    /** Where the asset stood when the incident was reported. */
    @Column(name = "school_id")
    private String schoolId;

    /** Whole VND spent on the repair, when there was a cost. */
    @Column(name = "repair_cost")
    private Long repairCost;

    @Column(name = "resolution")
    private String resolution;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
