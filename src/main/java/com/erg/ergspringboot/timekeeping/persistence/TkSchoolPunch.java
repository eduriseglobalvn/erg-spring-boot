package com.erg.ergspringboot.timekeeping.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** An IN or OUT at the school. Never read by day pay. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tk_school_punches")
public class TkSchoolPunch extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "assignment_id", nullable = false)
    private String assignmentId;

    @Column(name = "school_id", nullable = false)
    private String schoolId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false)
    private PunchDirection direction;

    @Column(name = "server_time", nullable = false)
    private Instant serverTime;

    @Column(name = "site_id", nullable = false)
    private String siteId;

    @Column(name = "lat", nullable = false, precision = 9, scale = 6)
    private BigDecimal lat;

    @Column(name = "lng", nullable = false, precision = 9, scale = 6)
    private BigDecimal lng;

    @Column(name = "accuracy_m", nullable = false)
    private Integer accuracyM;

    @Column(name = "distance_m", nullable = false)
    private Integer distanceM;

    @Column(name = "first_start", nullable = false)
    private Instant firstStart;

    @Column(name = "last_end", nullable = false)
    private Instant lastEnd;

    @Column(name = "late_minutes", nullable = false)
    private Integer lateMinutes = 0;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;
}
