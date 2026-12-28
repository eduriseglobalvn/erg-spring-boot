package com.erg.ergspringboot.timekeeping.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A tap on the punch button that did not become a punch. Evidence only: it never counts towards a day. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tk_punch_attempts")
public class TkPunchAttempt extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false)
    private PunchDirection direction;

    /** The device's own time of the tap. */
    @Column(name = "tapped_at", nullable = false)
    private Instant tappedAt;

    @Column(name = "reason")
    private String reason;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;
}
