package com.erg.ergspringboot.timekeeping.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tk_policies")
public class TkPolicy extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "school_id")
    private String schoolId;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "late_tolerance_min", nullable = false)
    private Integer lateToleranceMin = 5;

    @Column(name = "late_block_min", nullable = false)
    private Integer lateBlockMin = 15;

    @Column(name = "require_face", nullable = false)
    private Boolean requireFace = true;

    @Column(name = "allow_outside", nullable = false)
    private Boolean allowOutside = false;

    @Column(name = "explanations_per_month", nullable = false)
    private Integer explanationsPerMonth = 3;

    @Column(name = "explanation_window_days", nullable = false)
    private Integer explanationWindowDays = 31;

    @Column(name = "annual_leave_days", nullable = false)
    private Integer annualLeaveDays = 12;

    @Column(name = "seniority_step_years", nullable = false)
    private Integer seniorityStepYears = 5;

    @Column(name = "lock_day_of_month", nullable = false)
    private Integer lockDayOfMonth = 1;

    @Column(name = "in_opens_before_min", nullable = false)
    private Integer inOpensBeforeMin = 120;

    /** Minutes from midnight; 1440 = end of day. */
    @Column(name = "out_closes_at_min", nullable = false)
    private Integer outClosesAtMin = 1440;

    @Column(name = "in_remind_after_start_min", nullable = false)
    private Integer inRemindAfterStartMin = 60;

    @Column(name = "out_remind_after_end_min", nullable = false)
    private Integer outRemindAfterEndMin = 120;

    /** The punch at the school (company row only): minutes around the first and last assigned period. */
    @Column(name = "school_in_opens_before_min", nullable = false)
    private Integer schoolInOpensBeforeMin = 60;

    @Column(name = "school_in_remind_before_min", nullable = false)
    private Integer schoolInRemindBeforeMin = 30;

    @Column(name = "school_out_closes_after_min", nullable = false)
    private Integer schoolOutClosesAfterMin = 60;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approval_chains", nullable = false, columnDefinition = "jsonb")
    private String approvalChains = "{}";
}
