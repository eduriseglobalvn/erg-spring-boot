package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.timekeeping.PeriodStage;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.request.RequestServiceIT.Fixture;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

class PeriodLockServiceIT extends AdminITBase {

    private static final String T = "tk-lock-it";

    @Autowired PeriodLockService locks;

    private Fixture f;

    @BeforeEach
    void seed() {
        f = Fixture.seed(jdbc, T, "lk");
    }

    @Test
    void pendingRequestsInThePeriodBlockTheLock() {
        request(T, f.school(), f.teacher(), "LEAVE", "ANNUAL", LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 5),
                "PENDING");
        request(T, f.school(), f.lead(), "LEAVE", "SICK", LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 1),
                "PENDING");
        request(T, f.school(), f.vp(), "LEAVE", "SICK", LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 2), "PENDING");

        assertThatThrownBy(() -> locks.lock(T, "admin", f.school(), "2026-10"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getMessage()).isEqualTo("Còn 2 đơn chưa duyệt trong kỳ");
                });
    }

    @Test
    void lockIsIdempotentAndReopenNeedsAReasonAndIsAudited() {
        assertThat(locks.lock(T, "admin", f.school(), "2026-10").stage()).isEqualTo(PeriodStage.LOCKED);
        assertThat(locks.lock(T, "admin2", f.school(), "2026-10").lockedBy()).isEqualTo("admin"); // no-op

        assertThatThrownBy(() -> locks.reopen(T, "admin", f.school(), "2026-10", " "))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        var reopened = locks.reopen(T, "admin", f.school(), "2026-10", "Sửa công của cô Lan");

        assertThat(reopened.stage()).isEqualTo(PeriodStage.REVIEW);
        flush();
        assertThat(jdbc.queryForObject("select detail->>'reason' from tk_audit_log where tenant_id = ? and action ="
                + " 'REOPEN_PERIOD'", String.class, T)).isEqualTo("Sửa công của cô Lan");
        assertThat(jdbc.queryForObject("select count(*) from tk_period_locks where tenant_id = ? and reopened_at is null",
                Integer.class, T)).isZero();
    }

    @Test
    void lockingClosesTheMonthFirstSoAnInWithoutOutIsFrozenAsAMissingPunch() {
        String in = punch(T, f.school(), f.teacher(), "IN", Instant.parse("2026-10-30T00:25:00Z"), "VALID");
        day(T, f.school(), f.teacher(), LocalDate.of(2026, 10, 30), "FULL", "1.0", 0, null); // provisional row
        jdbc.update("update tk_days set in_punch_id = ? where tenant_id = ?", in, T);

        locks.lock(T, SchoolScope.TENANT, "admin", f.school(), "2026-10", true); // still in its explanation window
        flush();

        assertThat(jdbc.queryForMap("select status, missing from tk_days where tenant_id = ? and user_id = ?"
                + " and work_date = ?", T, f.teacher(), LocalDate.of(2026, 10, 30)))
                .containsEntry("status", "MISSING_PUNCH").containsEntry("missing", "OUT");
    }

    @Test
    void aMonthNotOverYetOrABadPeriodCannotBeLocked() {
        assertThatThrownBy(() -> locks.lock(T, "admin", f.school(), "2026-11"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> locks.lock(T, "admin", f.school(), "2026-1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values ('sch_lock_other', 'tk-lock-other', 'Khác', 'sch_lock_other', 'school', 'active', now(), now())");
        assertThatThrownBy(() -> locks.lock(T, "admin", "sch_lock_other", "2026-10"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> locks.reopen(T, "admin", "sch_lock_other", "2026-10", "Lý do"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    /** Today is 12/11: a 20-day window keeps 30/10 open until 19/11. */
    @Test
    void aMissingPunchStillInItsExplanationWindowHoldsTheLockUnlessForced() {
        punch(T, f.school(), f.teacher(), "IN", Instant.parse("2026-10-30T00:25:00Z"), "VALID");
        jdbc.update("insert into tk_policies (id, tenant_id, school_id, effective_from, explanation_window_days)"
                + " values ('pol-window', ?, ?, date '2026-01-01', 20)", T, f.school());

        assertThatThrownBy(() -> locks.lock(T, SchoolScope.TENANT, "admin", f.school(), "2026-10", false))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage())
                        .isEqualTo("Còn 1 người thiếu chấm công đang trong hạn giải trình, đến hết ngày 19/11/2026"));
        assertThat(locks.lock(T, SchoolScope.TENANT, "admin", f.school(), "2026-10", true).stage().name()).isEqualTo("LOCKED");
    }
}
