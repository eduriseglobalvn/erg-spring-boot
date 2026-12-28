package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.exception.ApiException;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayCorrectionCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayPunch;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayRecord;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchAttemptCommand;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchAttemptService;
import com.erg.ergspringboot.timekeeping.internal.request.RequestServiceIT.Fixture;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** "Sửa công" and the taps that never became a punch. Shift 07:30-11:30; today is 12/11/2026. */
class DayCorrectionServiceIT extends AdminITBase {

    private static final String T = "tk-correct-it";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 10);

    @Autowired DayCorrectionService corrections;
    @Autowired PunchAttemptService attempts;
    @Autowired DayAggregationService days;

    private Fixture f;

    @BeforeEach
    void seed() {
        f = Fixture.seed(jdbc, T, "cr");
    }

    @Test
    void aLostInIsSeenByHrAndTheCorrectedTimeMakesTheDayWholeForGood() {
        punch(T, f.school(), f.teacher(), "OUT", Instant.parse("2026-11-10T04:32:00Z"), "VALID");
        days.recompute(T, f.teacher(), DAY);
        attempts.record(T, f.teacher(), "tap-1", new PunchAttemptCommand(PunchDirection.IN, Instant.parse("2026-11-10T00:24:00Z"), "NETWORK"));
        attempts.record(T, f.teacher(), "tap-1", new PunchAttemptCommand(PunchDirection.IN, Instant.parse("2026-11-10T00:24:00Z"), "NETWORK"));
        flush();
        DayRecord before = read();
        assertThat(before.code()).isEqualTo("KC");
        assertThat(before.blockCode()).isNull();
        assertThat(before.attempts()).singleElement().satisfies(a -> assertThat(a.tappedAt()).isEqualTo("2026-11-10T00:24:00Z"));

        DayRecord after = correct(LocalTime.of(7, 24), null, "Mất mạng lúc chấm vào");
        assertThat(after.code()).isEqualTo("X");
        assertThat(after.units()).isEqualByComparingTo("1");
        assertThat(after.changes()).singleElement().satisfies(c -> {
            assertThat(c.by()).isEqualTo("admin user");
            assertThat(c.detail().toString()).contains("Mất mạng lúc chấm vào", "code=KC", "code=X");
        });

        days.recompute(T, f.teacher(), DAY); // the nightly catch-up or the month close
        flush();
        assertThat(read().code()).isEqualTo("X");
    }

    @Test
    void replacedPunchesAreKeptAsRejectedWithTheReason() {
        punch(T, f.school(), f.teacher(), "IN", Instant.parse("2026-11-10T02:00:00Z"), "VALID"); // 09:00
        punch(T, f.school(), f.teacher(), "OUT", Instant.parse("2026-11-10T04:32:00Z"), "VALID");

        DayRecord after = correct(LocalTime.of(7, 30), null, "Họp ở sở từ 7:30");

        assertThat(after.code()).isEqualTo("X");
        assertThat(after.punches()).hasSize(3);
        assertThat(after.punches()).filteredOn(p -> p.status().name().equals("REJECTED")).extracting(DayPunch::note)
                .containsExactly("Họp ở sở từ 7:30");
    }

    @Test
    void whatCannotBeCorrectedIsRefusedWithAReason() {
        assertCode(() -> correct(null, null, "x"), "TIME_REQUIRED");
        assertCode(() -> correct(LocalTime.of(7, 30), null, " "), "REASON_REQUIRED");
        assertCode(() -> correct(LocalTime.of(11, 0), LocalTime.of(8, 0), "x"), "INVALID_TIME");
        assertCode(() -> corrections.correct(T, SchoolScope.TENANT, f.teacher(), f.teacher(), DAY,
                new DayCorrectionCommand(LocalTime.of(7, 30), null, "x")), "OWN_DAY");
        assertCode(() -> corrections.correct(T, new SchoolScope(Set.of("sch_other")), "crAdmin", f.teacher(), DAY,
                new DayCorrectionCommand(LocalTime.of(7, 30), null, "x")), null);
        assertCode(() -> corrections.day("tk-other", SchoolScope.TENANT, f.teacher(), DAY), "NOT_FOUND");

        request(T, f.school(), f.teacher(), "LEAVE", "SICK", DAY, DAY, "APPROVED");
        assertThat(read().blockCode()).isEqualTo("APPROVED_REQUEST");
        assertCode(() -> correct(LocalTime.of(7, 30), null, "x"), "APPROVED_REQUEST");

        jdbc.update("insert into tk_period_locks (id, tenant_id, school_id, period, locked_at, locked_by)"
                + " values ('cr-lock', ?, ?, '2026-11', now(), 'hr')", T, f.school());
        assertCode(() -> correct(LocalTime.of(7, 30), null, "x"), "PERIOD_LOCKED");
    }

    private DayRecord read() {
        return corrections.day(T, SchoolScope.TENANT, f.teacher(), DAY);
    }

    private DayRecord correct(LocalTime in, LocalTime out, String reason) {
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at) values"
                + " ('crAdmin', ?, 'cr-admin@example.test', 'admin user', 'active', now(), now()) on conflict do nothing", T);
        return corrections.correct(T, SchoolScope.TENANT, "crAdmin", f.teacher(), DAY, new DayCorrectionCommand(in, out, reason));
    }

    private static void assertCode(Runnable call, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> {
            if (code != null) assertThat(e.getCode()).isEqualTo(code);
        });
    }
}
