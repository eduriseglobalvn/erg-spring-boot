package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchToday;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchCommand;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import org.junit.jupiter.api.Test;

/** The punch itself and what the teacher sees today. */
class SchoolPunchIT extends SchoolPunchITBase {

    @Test
    void todayShowsTheWindowsAndWhatTheButtonDoes() {
        assertThat(today()).isEmpty();
        assign();

        assertThat(today()).singleElement().satisfies(s -> {
            assertThat(s.schoolId()).isEqualTo(a);
            assertThat(s.sites()).hasSize(1);
            assertThat(s.periodStart()).isEqualTo(instant(THU, "14:00"));
            assertThat(s.inOpensAt()).isEqualTo(instant(THU, "13:00"));
            assertThat(s.inClosesAt()).isEqualTo(instant(THU, "15:30"));
            assertThat(s.outOpensAt()).isEqualTo(instant(THU, "15:30"));
            assertThat(s.outClosesAt()).isEqualTo(instant(THU, "16:30"));
            assertThat(s.nextDirection()).isEqualTo(IN);
            assertThat(s.blockCode()).isEqualTo("NOT_OPEN_YET");
            assertThat(s.reminder()).isNull();
        });
        at(THU, "14:05");
        assertThat(today()).singleElement().satisfies(s -> {
            assertThat(s.blockCode()).isNull();
            assertThat(s.lateMinutesIfNow()).isEqualTo(5);
            assertThat(s.reminder()).isEqualTo(IN);
        });
        punch(IN);
        assertThat(today()).singleElement().satisfies(s -> {
            assertThat(s.in().lateMinutes()).isEqualTo(5);
            assertThat(s.nextDirection()).isEqualTo(OUT);
            assertThat(s.blockCode()).isEqualTo("NOT_OPEN_YET");
            assertThat(s.reminder()).isNull();
        });
        at(THU, "15:30");
        assertThat(today().getFirst().reminder()).isEqualTo(OUT);
        punch(OUT);
        assertThat(today()).singleElement().satisfies(s -> {
            assertThat(s.nextDirection()).isNull();
            assertThat(s.blockCode()).isEqualTo("ALREADY_OUT");
            assertThat(s.reminder()).isNull();
        });
    }

    @Test
    void acceptsAtTheRadiusAndAtHundredMetresOfAccuracyOnly() {
        assign();
        at(THU, "14:00");
        refused("OUTSIDE_PUNCH_ZONE", () -> punches.punch(t, u, "k1", command(a, IN, 101, 10)));
        refused("GPS_TOO_WEAK", () -> punches.punch(t, u, "k2", command(a, IN, 0, 101)));
        refused("GPS_TOO_WEAK", () -> punches.punch(t, u, "k3",
                new SchoolPunchCommand(a, IN, 10.7, 106.6, null, false)));
        refused("LOCATION_REQUIRED", () -> punches.punch(t, u, "k4",
                new SchoolPunchCommand(a, IN, null, null, 10.0, false)));
        refused("MOCK_LOCATION", () -> punches.punch(t, u, "k5",
                new SchoolPunchCommand(a, IN, 10.7, 106.6, 10.0, true)));
        refused("INVALID_PUNCH", () -> punches.punch(t, u, "k6",
                new SchoolPunchCommand(a, IN, 91.0, 106.6, 10.0, false)));
        refused("IDEMPOTENCY_KEY_REQUIRED", () -> punches.punch(t, u, " ", command(a, IN, 0, 10)));
        assertThat(count()).isZero();

        SchoolPunchResult ok = punches.punch(t, u, "k7", command(a, IN, 100, 100));
        assertThat(ok.distanceM()).isEqualTo(100);
        assertThat(ok.lateMinutes()).isZero();
        assertThat(ok.messageVi()).isEqualTo("Đã chấm vào");
    }

    @Test
    void aRepeatedKeyAndASecondTapGiveTheStoredPunch() {
        assign();
        at(THU, "14:05");
        SchoolPunchResult first = punches.punch(t, u, "same", command(a, IN, 0, 10));
        assertThat(first.messageVi()).isEqualTo("Đã chấm vào, trễ 5 phút");
        flush();
        at(THU, "14:20");

        assertThat(punches.punch(t, u, "same", command(a, IN, 0, 10))).isEqualTo(first);
        SchoolPunchResult again = punches.punch(t, u, "other", command(a, IN, 0, 10));
        assertThat(again.alreadyPunched()).isTrue();
        assertThat(again.serverTime()).isEqualTo(first.serverTime());
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void refusesOutsideTheWindowTheAssignmentTheSchoolAndTheTenant() {
        refused("ASSIGNMENT_NOT_FOUND", () -> punches.punch(t, u, "n", command(a, IN, 0, 10)));
        assign();
        at(THU, "12:59");
        refused("OUTSIDE_PUNCH_WINDOW", () -> punches.punch(t, u, "w1", command(a, IN, 0, 10)));
        at(THU, "15:29");
        refused("OUTSIDE_PUNCH_WINDOW", () -> punches.punch(t, u, "w2", command(a, OUT, 0, 10)));
        at(THU, "14:00");
        refused("ASSIGNMENT_NOT_FOUND", () -> punches.punch(t, u, "s", command(b, IN, 0, 10)));
        refused("ASSIGNMENT_NOT_FOUND", () -> punches.punch("other", u, "t", command(a, IN, 0, 10)));
        assertThat(tracking.tracking("other", SchoolScope.TENANT, THU, null)).isEmpty();
        assertThat(count()).isZero();
    }

    @Test
    void aLockedPeriodBlocksThePunchAndTheReminder() {
        assign();
        jdbc.update("insert into tk_period_locks (id, tenant_id, school_id, period, locked_by, locked_at)"
                + " values (?, ?, ?, '2026-11', ?, now())", t + "-lock", t, a, admin);
        at(THU, "14:00");

        refused("PERIOD_LOCKED", () -> punches.punch(t, u, "l", command(a, IN, 0, 10)));
        assertThat(today().getFirst().blockCode()).isEqualTo("PERIOD_LOCKED");
        assertThat(today().getFirst().reminder()).isNull();
        assertThat(sent()).isEmpty();
    }

    @Test
    void severalPeriodsAtOneSchoolAreOnePairFromTheFirstToTheLast() {
        events.add(period(u, a, THU, "08:00", "08:45", 2, 1));
        assign(a, "4-AM-2", THU_SLOT);

        assertThat(today()).singleElement().satisfies(s -> {
            assertThat(s.periodStart()).isEqualTo(instant(THU, "08:00"));
            assertThat(s.periodEnd()).isEqualTo(instant(THU, "15:30"));
        });
        assertThat(rows()).hasSize(1);
    }

    @Test
    void theOutsideRadiusMessageSaysHowFar() {
        assign();
        at(THU, "14:00");

        assertThatThrownBy(() -> punches.punch(t, u, "far", command(a, IN, 250, 10)))
                .hasMessage("Bạn đang ở ngoài vùng chấm (cách 250 m)");
    }

    @Test
    void thePunchAndTrackingRoutesRefuseWhoHasNoRight() throws Exception {
        mvc.perform(post("/api/v1/timekeeping/me/school-punches").header("X-Tenant-ID", t).header("X-User-ID", u)
                        .header("X-Roles", "lms.instructor").header("X-Permissions", "timekeeping.read")
                        .header("Idempotency-Key", "route-403").contentType(APPLICATION_JSON)
                        .content("{\"schoolId\":\"" + a + "\",\"direction\":\"IN\",\"lat\":10.7,\"lng\":106.6,"
                                + "\"accuracyM\":10,\"mockReported\":false}"))
                .andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/timekeeping/admin/school-punches?date=" + THU).header("X-Tenant-ID", t)
                        .header("X-User-ID", u).header("X-Roles", "lms.instructor")
                        .header("X-Permissions", "timekeeping.self"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aPeriodMovedToAnotherDayIsNotFollowedAndATimeChangeIs() {
        assign();
        events.clear();
        events.add(period(u, a, THU.plusDays(1), "14:00", "15:30", 6, 2));
        assertThat(today()).isEmpty();

        events.clear();
        events.add(period(u, a, THU, "14:30", "16:00", 6, 2));
        assertThat(today().getFirst().periodStart()).isEqualTo(instant(THU, "14:30"));
    }

    @Test
    void twoSchoolsOnOneDayAreTwoPairs() {
        site(t, b, t + "-siteB", 100);
        events.add(period(u, b, THU, "14:30", "15:15", 7, 1));
        assign();
        assign(b, "4-PM-7");
        at(THU, "14:00");
        punch(IN);

        assertThat(today()).extracting(SchoolPunchToday::schoolId, SchoolPunchToday::nextDirection)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(a, OUT),
                        org.assertj.core.groups.Tuple.tuple(b, IN));
        assertThat(rows()).hasSize(2);
    }

    @Test
    void fourPunchesLeaveThePaidDayAsItWas() {
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values (?, ?, ?, 'Ca', '08:00', '17:00', 1, '{4}', '2026-11-01T00:00:00Z')",
                t + "-shift", t, a);
        forgetCachedSchoolSetup();
        assign();
        at(THU, "07:00");
        saveTimes(240, 240, 240);
        at(THU, "08:30");
        dayPunches.punch(t, u, "d-in", new PunchCommand(IN, null, null, null, false, null, null));
        flush();
        String paid = dayPay();
        at(THU, "14:05");
        punch(IN);
        at(THU, "15:30");
        punch(OUT);
        assertThat(dayPay()).isEqualTo(paid);
        at(THU, "17:00");
        dayPunches.punch(t, u, "d-out", new PunchCommand(OUT, null, null, null, false, null, null));
        flush();

        assertThat(jdbc.queryForObject("select work_units from tk_days where tenant_id = ? and user_id = ?",
                java.math.BigDecimal.class, t, u)).isEqualByComparingTo("1");
        assertThat(jdbc.queryForObject("select late_minutes from tk_days where tenant_id = ? and user_id = ?",
                Integer.class, t, u)).isEqualTo(30);
        assertThat(count()).isEqualTo(2);
    }

    /** Everything day pay is read from: the day punches and the day rows. */
    private String dayPay() {
        flush();
        return jdbc.queryForList("select direction, server_time, status from tk_punches where tenant_id = ?"
                + " order by server_time", t).toString()
                + jdbc.queryForList("select * from tk_days where tenant_id = ?", t).toString();
    }

    @Test
    void anUnreadableTimetableLeavesTheDayViewWorkingAndRefusesTheSchoolPunch() {
        assign();
        at(THU, "14:00");
        org.mockito.Mockito.doThrow(new IllegalStateException("down")).when(timetable)
                .periods(anyString(), any(), any(), anyString(), any(), any());

        assertThat(today()).isEmpty();
        refused("SCHEDULE_UNAVAILABLE", () -> punches.punch(t, u, "x", command(a, IN, 0, 10)));
        refused("SCHEDULE_UNAVAILABLE", () -> rows());
        assertThat(sent()).isEmpty();
    }

    @Test
    void theRouteTakesAPunchWithItsKeyFromSomeoneWhoPunches() throws Exception {
        assign();
        at(THU, "14:00");
        String body = "{\"schoolId\":\"" + a + "\",\"direction\":\"IN\",\"lat\":10.7,\"lng\":106.6,"
                + "\"accuracyM\":10,\"mockReported\":false}";

        mvc.perform(post("/api/v1/timekeeping/me/school-punches").header("X-Tenant-ID", t).header("X-User-ID", u)
                        .header("X-Roles", "lms.instructor").header("X-Permissions", "timekeeping.self")
                        .header("Idempotency-Key", "route-1").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.direction").value("IN"))
                .andExpect(jsonPath("$.data.siteName").value("Cổng"));
    }
}
