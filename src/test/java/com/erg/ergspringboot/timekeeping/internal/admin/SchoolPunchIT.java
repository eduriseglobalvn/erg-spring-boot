package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolInState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolOutState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRow;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchToday;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.CompanySettingsCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchCommand;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.me.SelfViewService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchService;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchReminderJob;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Punching, tracking and reminders at the school. u1 teaches at school A on Thursday 12/11/2026, 14:00–15:30. */
class SchoolPunchIT extends AdminITBase {

    private static final LocalDate THU = TODAY;
    private static final String THU_SLOT = "4-PM-6";
    /** Metres of latitude, for points at a known distance from the site. */
    private static final double DEG_PER_M = 1 / 111_194.93;

    @Autowired SchoolAssignmentService assignments;
    @Autowired SchoolPunchService punches;
    @Autowired SchoolPunchReminderJob job;
    @Autowired CompanySettingsService companySettings;
    @Autowired SelfViewService self;
    @Autowired PunchService dayPunches;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired com.erg.ergspringboot.timekeeping.internal.school.SchoolTrackingService tracking;
    @MockitoBean TeachingPeriodReadPort timetable;
    @MockitoBean Clock clock;

    private final List<TeachingPeriod> events = new ArrayList<>();
    private String t;
    private String a;
    private String b;
    private String u;
    private String admin;
    private String siteA;

    @BeforeEach
    void seed() {
        t = "tksp-" + UUID.randomUUID().toString().substring(0, 8);
        a = t + "-A";
        b = t + "-B";
        u = t + "-u1";
        admin = t + "-admin";
        siteA = t + "-siteA";
        for (String school : List.of(a, b)) {
            jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                    + " values (?, ?, ?, ?, 'school', 'active', now(), now())", school, t, "Trường " + school, school);
        }
        site(a, siteA, 100);
        teacher(t, u, a, "Người A");
        events.clear();
        for (LocalDate week = THU; week.isBefore(THU.plusDays(35)); week = week.plusWeeks(1)) {
            events.add(period(u, a, week, "14:00", "15:30", 6, 2));
        }
        when(timetable.periods(anyString(), any(), any(), anyString(), any(), any())).thenAnswer(call -> {
            LocalDate from = call.getArgument(1);
            LocalDate to = call.getArgument(2);
            String school = call.getArgument(4);
            String teacher = call.getArgument(5);
            return events.stream().filter(e -> {
                LocalDate day = e.start().atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate();
                return !day.isBefore(from) && !day.isAfter(to) && (school == null || e.schoolId().equals(school))
                        && (teacher == null || e.teacherUserId().equals(teacher));
            }).toList();
        });
        at(THU, "07:00");
    }

    private void site(String school, String id, int radius) {
        jdbc.update("insert into tk_sites (id, tenant_id, school_id, name, lat, lng, radius_m)"
                + " values (?, ?, ?, 'Cổng', 10.7, 106.6, ?)", id, t, school, radius);
        forgetCachedSchoolSetup();
    }

    private static TeachingPeriod period(String user, String school, LocalDate date, String from, String to, int no,
            int count) {
        return new TeachingPeriod(UUID.randomUUID().toString(), user, "Người A", "MAIN", "c1", "6A1", "s1", "Tin học",
                school, school, "l1", "Khối 6", instant(date, from), instant(date, to), no, count, "grade-6", List.of());
    }

    private void at(LocalDate date, String time) {
        setClock(clock, instant(date, time));
    }

    private SchoolAssignment assign() {
        return assign(a, THU_SLOT);
    }

    private SchoolAssignment assign(String school, String... slots) {
        SchoolAssignment created = assignments.create(t, SchoolScope.TENANT, admin,
                new SchoolAssignmentCommand(u, school, List.of(slots), THU, THU.plusDays(28)));
        flush();
        return created;
    }

    private static SchoolPunchCommand command(String school, PunchDirection direction, double metresNorth,
            double accuracy) {
        return new SchoolPunchCommand(school, direction, 10.7 + metresNorth * DEG_PER_M, 106.6, accuracy, false);
    }

    private SchoolPunchResult punch(PunchDirection direction) {
        SchoolPunchResult result = punches.punch(t, u, UUID.randomUUID().toString(), command(a, direction, 0, 10));
        flush();
        return result;
    }

    private void refused(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(TimekeepingException.class,
                e -> assertThat(e.getCode()).isEqualTo(code));
    }

    private List<SchoolPunchToday> today() {
        return self.today(t, u).schoolPunches();
    }

    private List<SchoolPunchRow> rows() {
        return tracking.tracking(t, SchoolScope.TENANT, THU, null);
    }

    private int count() {
        flush();
        return jdbc.queryForObject("select count(*) from tk_school_punches where tenant_id = ?", Integer.class, t);
    }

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
    void outWithoutInIsTakenButNeverComplete() {
        assign();
        at(THU, "15:45");
        punch(OUT);

        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.MISSING);
            assertThat(r.outState()).isEqualTo(SchoolOutState.DONE);
        });
    }

    @Test
    void trackingFollowsTheDay() {
        assign();
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.name()).isEqualTo("Người A");
            assertThat(r.schoolName()).isEqualTo("Trường " + a);
            assertThat(r.inState()).isEqualTo(SchoolInState.NOT_OPEN);
            assertThat(r.outState()).isEqualTo(SchoolOutState.NOT_OPEN);
        });
        at(THU, "13:30");
        assertThat(rows().getFirst().inState()).isEqualTo(SchoolInState.PENDING);
        at(THU, "14:05");
        punch(IN);
        at(THU, "15:45");
        assertThat(rows().getFirst()).satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.LATE);
            assertThat(r.lateMinutes()).isEqualTo(5);
            assertThat(r.outState()).isEqualTo(SchoolOutState.PENDING);
        });
        at(THU, "16:31");
        assertThat(rows().getFirst().outState()).isEqualTo(SchoolOutState.MISSING);
        assertThat(tracking.tracking(t, new SchoolScope(java.util.Set.of(b)), THU, null)).isEmpty();
        refused("SCHOOL_SCOPE_FORBIDDEN",
                () -> tracking.tracking(t, new SchoolScope(java.util.Set.of(b)), THU, a));
    }

    @Test
    void aStopKeepsThePunchAndNeverTurnsIntoAMissingOut() {
        SchoolAssignment created = assign();
        at(THU, "14:00");
        punch(IN);
        at(THU, "15:00");
        assignments.stop(t, SchoolScope.TENANT, admin, created.id());
        flush();
        at(THU, "23:00");

        assertThat(today()).isEmpty();
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.ON_TIME);
            assertThat(r.outState()).isNull();
        });
    }

    @Test
    void aStopBeforeTheEndLeavesNoRow() {
        SchoolAssignment created = assign();
        at(THU, "15:00");
        assignments.stop(t, SchoolScope.TENANT, admin, created.id());
        flush();
        at(THU, "23:00");

        assertThat(rows()).isEmpty();
    }

    @Test
    void aHolidayAsksNothing() {
        assign();
        jdbc.update("insert into tk_holidays (id, tenant_id, school_id, holiday_date, name)"
                + " values (?, ?, ?, ?, 'Nghỉ')", t + "-h", t, a, java.sql.Date.valueOf(THU));
        at(THU, "14:00");

        assertThat(today()).isEmpty();
        assertThat(rows()).isEmpty();
        assertThat(sent()).isEmpty();
    }

    @Test
    void aCompanySaturdayOffStillAsksForTheAssignedPeriod() {
        LocalDate saturday = THU.plusDays(2);
        events.add(period(u, a, saturday, "08:00", "08:45", 2, 1));
        assign(a, THU_SLOT, "6-AM-2");
        jdbc.update("insert into tk_saturday_modes (id, tenant_id, work_date, mode) values (?, ?, ?, 'UNPAID_OFF')",
                t + "-sat", t, java.sql.Date.valueOf(saturday));
        at(saturday, "07:30");

        assertThat(today()).singleElement().satisfies(s -> assertThat(s.nextDirection()).isEqualTo(IN));
        assertThat(sent()).hasSize(1);
    }

    @Test
    void halfDayLeaveFreesOnlyThatHalf() {
        events.add(period(u, a, THU, "08:00", "08:45", 2, 1));
        assign(a, "4-AM-2", THU_SLOT);
        leave("AM");

        assertThat(today().getFirst().periodStart()).isEqualTo(instant(THU, "14:00"));
        assertThat(rows().getFirst().onLeave()).isFalse();
    }

    @Test
    void fullDayLeaveAsksNothingAndSaysSo() {
        assign();
        leave("FULL");
        at(THU, "14:00");

        assertThat(today()).isEmpty();
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.onLeave()).isTrue();
            assertThat(r.inState()).isNull();
            assertThat(r.outState()).isNull();
        });
        assertThat(sent()).isEmpty();
    }

    @Test
    void trackingAsksNothingOfSomeoneWhoNoLongerPunchesButKeepsTheirPunches() {
        assign();
        at(THU, "14:00");
        jdbc.update("update users set status = 'disabled' where id = ?", u);
        entityManager.clear();
        assertThat(rows()).isEmpty();

        jdbc.update("update users set status = 'active' where id = ?", u);
        entityManager.clear();
        punch(IN);
        jdbc.update("delete from user_roles where user_id = ?", u);
        entityManager.clear();
        at(THU, "23:00");
        assertThat(rows()).singleElement().satisfies(r -> assertThat(r.inState()).isEqualTo(SchoolInState.ON_TIME));
    }

    @Test
    void anApprovedBusinessTripAsksNothing() {
        assign();
        String id = request(t, a, u, "BUSINESS", null, THU, THU, "APPROVED");
        jdbc.update("update tk_requests set part = 'FULL' where id = ?", id);
        at(THU, "14:00");

        assertThat(today()).isEmpty();
        assertThat(rows()).singleElement().satisfies(r -> assertThat(r.onLeave()).isTrue());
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
    void afternoonLeaveFreesOnlyTheAfternoon() {
        events.add(period(u, a, THU, "08:00", "08:45", 2, 1));
        assign(a, "4-AM-2", THU_SLOT);
        leave("PM");

        assertThat(today()).singleElement()
                .satisfies(s -> assertThat(s.periodEnd()).isEqualTo(instant(THU, "08:45")));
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

    private void leave(String part) {
        String id = request(t, a, u, "LEAVE", "ANNUAL", THU, THU, "APPROVED");
        jdbc.update("update tk_requests set part = ? where id = ?", part, id);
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
        site(b, t + "-siteB", 100);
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

    @Test
    void aSchoolWithNoActiveSiteAccusesNobodyUntilOneIsBack() {
        assign();
        siteActive(false);
        at(THU, "23:00");
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isNull();
            assertThat(r.outState()).isNull();
        });

        siteActive(true);
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.MISSING);
            assertThat(r.outState()).isEqualTo(SchoolOutState.MISSING);
        });
    }

    @Test
    void aPunchMadeBeforeTheSitesWentStays() {
        assign();
        at(THU, "14:00");
        punch(IN);
        siteActive(false);
        at(THU, "23:00");

        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.ON_TIME);
            assertThat(r.outState()).isNull();
        });
        assertThat(tracking.tracking("other", SchoolScope.TENANT, THU, null)).isEmpty();
    }

    private void siteActive(boolean active) {
        flush();
        jdbc.update("update tk_sites set active = ? where id = ?", active, siteA);
        forgetCachedSchoolSetup();
        entityManager.clear();
    }

    @Test
    void theJobDoesNotReadTheTimetableWhileNoWindowCanBeOpen() {
        assign();
        at(THU, "03:00");
        org.mockito.Mockito.clearInvocations(timetable);

        job.remindDue();

        org.mockito.Mockito.verifyNoInteractions(timetable);
    }

    @Test
    void trackingShowsTheEndItsOutStateIsCountedFrom() {
        assign();
        at(THU, "14:00");
        punch(IN);
        events.clear();
        events.add(period(u, a, THU, "14:00", "16:00", 6, 2));

        assertThat(rows()).singleElement().satisfies(r -> assertThat(r.periodEnd()).isEqualTo(instant(THU, "16:00")));
    }

    @Test
    void aPersonOrSchoolWithNoNameDoesNotTakeThePageDown() {
        assign();
        flush();
        jdbc.update("update users set full_name = null where id = ?", u);
        jdbc.update("update education_units set name = null where id = ?", a);
        entityManager.clear();
        at(THU, "14:00");

        assertThat(today()).hasSize(1);
        assertThat(rows()).singleElement().satisfies(r -> assertThat(r.userId()).isEqualTo(u));
    }

    @Test
    void aStoppedAssignmentGivesNoLeaveRowAfterTheStop() {
        SchoolAssignment running = assign();
        LocalDate nextWeek = THU.plusWeeks(1);
        events.add(period(u, a, nextWeek, "14:00", "15:30", 6, 2));
        fullDayLeave(THU);
        fullDayLeave(nextWeek);
        at(THU, "17:00");
        assignments.stop(t, SchoolScope.TENANT, admin, running.id());
        flush();

        assertThat(rows()).singleElement().satisfies(r -> assertThat(r.onLeave()).isTrue());
        assertThat(tracking.tracking(t, SchoolScope.TENANT, nextWeek, null)).isEmpty();
    }

    @Test
    void anAssignmentStoppedBeforeItStartedGivesNoLeaveRow() {
        SchoolAssignment later = assignments.create(t, SchoolScope.TENANT, admin,
                new SchoolAssignmentCommand(u, a, List.of(THU_SLOT), THU.plusDays(1), THU.plusDays(28)));
        flush();
        assignments.stop(t, SchoolScope.TENANT, admin, later.id());
        flush();
        LocalDate nextWeek = THU.plusWeeks(1);
        events.add(period(u, a, nextWeek, "14:00", "15:30", 6, 2));
        fullDayLeave(nextWeek);

        assertThat(tracking.tracking(t, SchoolScope.TENANT, nextWeek, null)).isEmpty();
    }

    private void fullDayLeave(LocalDate date) {
        String id = request(t, a, u, "LEAVE", "ANNUAL", date, date, "APPROVED");
        jdbc.update("update tk_requests set part = 'FULL' where id = ?", id);
    }

    /** Everything day pay is read from: the day punches and the day rows. */
    private String dayPay() {
        flush();
        return jdbc.queryForList("select direction, server_time, status from tk_punches where tenant_id = ?"
                + " order by server_time", t).toString()
                + jdbc.queryForList("select * from tk_days where tenant_id = ?", t).toString();
    }

    @Test
    void remindsInOnceThenOutOnlyWhoPunchedIn() {
        assign();
        at(THU, "13:25");
        assertThat(sent()).isEmpty();

        at(THU, "13:30");
        assertThat(sent()).singleElement().satisfies(r -> {
            assertThat(r.idempotencyKey()).isEqualTo("tk-school-in:" + u + ":" + a + ":2026-11-12");
            assertThat(r.eventType()).isEqualTo("TIMEKEEPING_PUNCH_REMINDER");
            assertThat(r.title()).isEqualTo("Bạn chưa chấm vào tại trường");
            assertThat(r.actionUrl()).isEqualTo("/teacher/timekeeping#tai-truong");
            assertThat(r.userIds()).containsExactly(u);
            assertThat(r.data().get("pushExpiresAt")).isEqualTo(instant(THU, "15:30").toString());
        });

        at(THU, "15:35");
        assertThat(sent()).isEmpty();

        at(THU, "14:00");
        punch(IN);
        assertThat(sent()).isEmpty();
        at(THU, "15:35");
        assertThat(sent()).singleElement().satisfies(r -> {
            assertThat(r.idempotencyKey()).isEqualTo("tk-school-out:" + u + ":" + a + ":2026-11-12");
            assertThat(r.title()).isEqualTo("Bạn chưa chấm ra tại trường");
        });
        punch(OUT);
        assertThat(sent()).isEmpty();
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

    private void saveTimes(String tenant, Integer opens, Integer remind, Integer closes) {
        // the test is one transaction: forget what a refused save left changed in memory, as its rollback would
        entityManager.clear();
        var expected = companySettings.companySettings(tenant, SchoolScope.TENANT).policy().updatedAt();
        companySettings.saveCompanySettings(tenant, SchoolScope.TENANT, admin, new CompanySettingsCommand(null, null,
                null, null, null, null, null, null, null, null, null, opens, remind, closes, expected));
        flush();
    }

    private void saveTimes(Integer opens, Integer remind, Integer closes) {
        saveTimes(t, opens, remind, closes);
    }

    private void assertTimes(int opens, int remind, int closes) {
        entityManager.clear();
        var policy = companySettings.companySettings(t, SchoolScope.TENANT).policy();
        assertThat(List.of(policy.schoolInOpensBeforeMin(), policy.schoolInRemindBeforeMin(),
                policy.schoolOutClosesAfterMin())).containsExactly(opens, remind, closes);
    }

    @Test
    void theThreeTimesDefaultToSixtyThirtySixtyAndKeepWithinTheirLimits() {
        assertTimes(60, 30, 60);
        saveTimes(5, 0, 5);
        assertTimes(5, 0, 5);
        saveTimes(240, 240, 240);
        assertTimes(240, 240, 240);

        refused("OUT_OF_RANGE", () -> saveTimes(4, 0, null));
        refused("OUT_OF_RANGE", () -> saveTimes(241, null, null));
        refused("OUT_OF_RANGE", () -> saveTimes(null, -1, null));
        refused("OUT_OF_RANGE", () -> saveTimes(null, null, 4));
        refused("OUT_OF_RANGE", () -> saveTimes(null, null, 241));
        assertTimes(240, 240, 240);
    }

    @Test
    void aReminderEarlierThanTheOpeningIsRefusedAndAnOldClientKeepsTheStoredTimes() {
        saveTimes(90, 45, 120);
        saveTimes(null, null, null);
        assertTimes(90, 45, 120);

        assertThatThrownBy(() -> saveTimes(null, 91, null)).hasMessageContaining("không được sớm hơn giờ mở");
        assertThatThrownBy(() -> saveTimes(44, null, null)).hasMessageContaining("không được sớm hơn giờ mở");
        saveTimes(null, 90, null);
        assertTimes(90, 90, 120);
    }

    @Test
    void theButtonTheTrackingThePopupAndTheJobFollowTheSettingsAtBothSchools() {
        site(b, t + "-siteB", 100);
        events.add(period(u, b, THU, "14:30", "15:15", 7, 1));
        assign();
        assign(b, "4-PM-7");
        saveTimes(90, 10, 120);

        assertThat(today()).extracting(SchoolPunchToday::schoolId, SchoolPunchToday::inOpensAt,
                        SchoolPunchToday::outClosesAt)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(a, instant(THU, "12:30"), instant(THU, "17:30")),
                        org.assertj.core.groups.Tuple.tuple(b, instant(THU, "13:00"), instant(THU, "17:15")));
        at(THU, "12:29");
        refused("OUTSIDE_PUNCH_WINDOW", () -> punches.punch(t, u, "e1", command(a, IN, 0, 10)));
        at(THU, "13:49");
        assertThat(today()).extracting(SchoolPunchToday::reminder).containsExactly(null, null);
        assertThat(sent()).isEmpty();

        at(THU, "13:50");
        assertThat(today()).extracting(SchoolPunchToday::reminder).containsExactly(IN, null);
        assertThat(sent()).singleElement().satisfies(r -> {
            assertThat(r.idempotencyKey()).isEqualTo("tk-school-in:" + u + ":" + a + ":2026-11-12");
            assertThat(r.data().get("pushExpiresAt")).isEqualTo(instant(THU, "15:30").toString());
        });
        at(THU, "14:20");
        assertThat(today()).extracting(SchoolPunchToday::reminder).containsExactly(IN, IN);
        assertThat(sent()).extracting(AdminSendRequest::idempotencyKey).containsExactlyInAnyOrder(
                "tk-school-in:" + u + ":" + a + ":2026-11-12", "tk-school-in:" + u + ":" + b + ":2026-11-12");

        punch(IN);
        at(THU, "17:30");
        assertThat(rows()).filteredOn(r -> r.schoolId().equals(a)).singleElement()
                .satisfies(r -> assertThat(r.outState()).isEqualTo(SchoolOutState.PENDING));
        punch(OUT);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {30, 120, 240})
    void theInReminderLastsNinetyMinutesIntoTheFirstPeriodWhateverItsStart(int remind) {
        events.clear();
        events.add(period(u, a, THU, "14:00", "16:30", 6, 2));
        assign();
        saveTimes(240, remind, null);
        java.time.Instant starts = instant(THU, "14:00").minus(java.time.Duration.ofMinutes(remind));

        setClock(clock, starts);
        assertThat(today().getFirst().reminder()).isEqualTo(IN);
        assertThat(sent()).singleElement().satisfies(
                r -> assertThat(r.data().get("pushExpiresAt")).isEqualTo(instant(THU, "15:30").toString()));
        at(THU, "15:29");
        assertThat(today().getFirst().reminder()).isEqualTo(IN);
        assertThat(sent()).hasSize(1);
        at(THU, "15:30");
        assertThat(today().getFirst().reminder()).isNull();
        assertThat(sent()).isEmpty();
    }

    @Test
    void aChangeOfTheTimesIsAuditedWithTheOldAndNewValues() {
        saveTimes(90, 45, 120);
        saveTimes(100, 50, 130);

        assertThat(jdbc.queryForList("select (detail->'before'->>'schoolInOpensBeforeMin') || '/'"
                + " || (detail->'before'->>'schoolInRemindBeforeMin') || '/'"
                + " || (detail->'before'->>'schoolOutClosesAfterMin') || ' > '"
                + " || (detail->'after'->>'schoolInOpensBeforeMin') || '/'"
                + " || (detail->'after'->>'schoolInRemindBeforeMin') || '/'"
                + " || (detail->'after'->>'schoolOutClosesAfterMin') from tk_audit_log"
                + " where tenant_id = ? and action = 'UPDATE_POLICY'", String.class, t))
                .containsExactlyInAnyOrder("60/30/60 > 90/45/120", "90/45/120 > 100/50/130");
    }

    @Test
    void theJobStillReadsTheTimetableInTimeForAFourHourOpening() {
        assign();
        saveTimes(240, 240, null);
        at(THU, "07:59");
        org.mockito.Mockito.clearInvocations(timetable);
        job.remindDue();
        org.mockito.Mockito.verifyNoInteractions(timetable);

        at(THU, "10:00");
        assertThat(sent()).hasSize(1);
    }

    @Test
    void aChangeLeavesThePastDaysAsTheyWere() {
        SchoolAssignment running = assign();
        saveTimes(null, null, 60);
        at(THU, "16:00");
        assignments.stop(t, SchoolScope.TENANT, admin, running.id());
        flush();
        assertThat(rows()).singleElement().satisfies(r -> assertThat(r.outState()).isNull());

        at(THU.plusDays(1), "08:00");
        saveTimes(null, null, 5);

        // with 5 minutes that OUT would have closed before the stop and turned into a missing one
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.MISSING);
            assertThat(r.outState()).isNull();
        });
    }

    @Test
    void anotherTenantsSettingsChangeNothingHere() {
        assign();
        saveTimes(t + "-other", 240, 240, 240);

        assertTimes(60, 30, 60);
        assertThat(today().getFirst().inOpensAt()).isEqualTo(instant(THU, "13:00"));
        assertThat(today().getFirst().outClosesAt()).isEqualTo(instant(THU, "16:30"));
    }

    private List<AdminSendRequest> sent() {
        clearInvocations(notifications);
        job.remindDue();
        ArgumentCaptor<AdminSendRequest> requests = ArgumentCaptor.forClass(AdminSendRequest.class);
        verify(notifications, atLeast(0)).send(org.mockito.ArgumentMatchers.eq(t), anyString(), requests.capture());
        return requests.getAllValues();
    }
}
