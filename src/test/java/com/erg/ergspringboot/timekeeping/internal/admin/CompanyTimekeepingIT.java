package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.erg.ergspringboot.timekeeping.DayPart;
import com.erg.ergspringboot.timekeeping.HolidayKind;
import com.erg.ergspringboot.timekeeping.HolidayPayMode;
import com.erg.ergspringboot.timekeeping.HolidayTeachingAction;
import com.erg.ergspringboot.timekeeping.LeaveKind;
import com.erg.ergspringboot.timekeeping.SaturdayMode;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.CompanySettingsCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Timesheet;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetAll;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TimesheetRow;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.TodayView;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.me.SelfViewService;
import com.erg.ergspringboot.timekeeping.internal.request.LeaveBalanceService;
import com.erg.ergspringboot.timekeeping.internal.request.RequestService;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/**
 * Issue 303: one company-wide rule. The company's two shifts and policy are saved on Sun 01/11/2026 (as the migration
 * seeds them), the days under test follow.
 */
class CompanyTimekeepingIT extends AdminITBase {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String ME = "/api/v1/timekeeping/me";
    private static final String ADMIN = "/api/v1/timekeeping/admin";
    private static final LocalDate THU = LocalDate.of(2026, 11, 12);
    private static final LocalDate SAT = LocalDate.of(2026, 11, 14);

    @Autowired MockMvc mvc;
    @Autowired TimekeepingConfigService config;
    @Autowired CompanySettingsService companySettings;
    @Autowired SiteShiftConfigService siteShifts;
    @Autowired HolidayService holidays;
    @Autowired SaturdayModeService saturdays;
    @Autowired DayAggregationService aggregation;
    @Autowired SelfViewService self;
    @Autowired RequestService requestService;
    @Autowired LeaveBalanceService leaveBalance;
    @Autowired TimesheetService sheets;
    @Autowired WorkContextResolver context;
    @MockitoBean Clock clock;

    private String tenant;
    private String root;
    private String teacher;
    private String weekShift;
    private String saturdayShift;

    @BeforeEach
    void company() {
        tenant = "t303-" + UUID.randomUUID().toString().substring(0, 8);
        teacher = tenant + "-gv";
        at(LocalDate.of(2026, 11, 1), "09:00");
        root = unit("root", null);
        teacher(tenant, teacher, root, "Cô Lan");
        weekShift = companyShift("Ca hành chính", "08:00", "17:00", "1", List.of(1, 2, 3, 4, 5));
        saturdayShift = companyShift("Ca thứ 7", "08:00", "12:00", "0.5", List.of(6));
        saveSettings(null, null);
    }

    @Test
    void punchesWithoutASiteASchoolShiftOrAFace() throws Exception {
        at(THU, "07:00");
        TodayView before = self.today(tenant, teacher);
        assertThat(before.shift().name()).isEqualTo("Ca hành chính");
        assertThat(before.nextDirection().name()).isEqualTo("IN");
        assertThat(before.blockCode()).isNull();
        assertThat(before.inOpensAt()).isEqualTo("06:00");
        assertThat(before.outClosesAt()).isEqualTo("24:00");
        assertThat(before.remote()).isTrue();
        assertThat(before.requireFace()).isFalse();
        assertThat(before.locationRequired()).isFalse();

        assertThat(punch(teacher, "IN")).isEqualTo("200");

        flush();
        assertThat(jdbc.queryForMap("select method, remote, lat, lng, photo_key, site_id, school_id from tk_punches"
                + " where user_id = ?", teacher)).containsEntry("method", "WEB").containsEntry("remote", false)
                .containsEntry("lat", null).containsEntry("lng", null).containsEntry("photo_key", null)
                .containsEntry("site_id", null).containsEntry("school_id", root);
    }

    @Test
    void staffWithNoSchoolAreListedInTheRootUnit() throws Exception {
        String staff = tenant + "-nv";
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values (?, ?, ?, 'Anh Ba', 'active', now(), now())", staff, tenant, staff + "@example.test");
        at(THU, "07:00");

        assertThat(punch(staff, "IN")).isEqualTo("200");

        flush();
        assertThat(jdbc.queryForObject("select school_id from tk_days where user_id = ?", String.class, staff))
                .isEqualTo(root);
    }

    @Test
    void aTeacherOfTwoSchoolsFollowsTheCompanyShift() {
        String first = unit("a", root);
        String second = unit("b", root);
        jdbc.update("update user_access_scopes set education_unit_id = ? where user_id = ?", first, teacher);
        legacyShift(second, "13:00", "17:00", List.of(1, 2, 3, 4, 5, 6));
        at(THU, "07:00");

        assertThat(self.today(tenant, teacher).shift().name()).isEqualTo("Ca hành chính");
    }

    @Test
    void settingsSavedTodayApplyToTodaysPunch() throws Exception {
        at(THU, "07:00");
        saveSettings(10, null);
        at(THU, "08:08");

        assertThat(punch(teacher, "IN")).isEqualTo("200");

        assertThat(dayColumn(teacher, THU, "late_minutes")).isEqualTo(0);
    }

    @Test
    void theWindowsBoundaries() throws Exception {
        at(THU, "05:59");
        assertThat(punch(teacher, "IN"))
                .isEqualTo("422 OUTSIDE_PUNCH_WINDOW Chưa tới giờ chấm vào, mở từ 06:00");
        assertThat(self.today(tenant, teacher).blockCode()).isEqualTo("NOT_OPEN_YET");
        String early = colleague("early");
        String onTime = colleague("ontime");
        String late = colleague("late");
        String closing = colleague("closing");
        at(THU, "06:00");
        assertThat(punch(early, "IN")).isEqualTo("200");
        at(THU, "08:05");
        assertThat(punch(onTime, "IN")).isEqualTo("200");
        assertThat(dayColumn(onTime, THU, "late_minutes")).isEqualTo(0);
        at(THU, "08:06");
        assertThat(punch(late, "IN")).isEqualTo("200");
        assertThat(dayColumn(late, THU, "late_minutes")).isEqualTo(6);
        assertThat(dayColumn(late, THU, "deduct_minutes")).isEqualTo(15);
        at(THU, "17:00");
        assertThat(punch(closing, "IN")).isEqualTo("200");

        at(THU, "18:01");
        aggregation.recompute(tenant, early, THU);
        flush();
        assertThat(dayColumn(early, THU, "missing")).isNull();
        assertThat(self.today(tenant, early).nextDirection().name()).isEqualTo("OUT");
        assertThat(self.today(tenant, early).blockCode()).isNull();
        // no IN and the shift is over: only the OUT is left
        assertThat(self.today(tenant, teacher).nextDirection().name()).isEqualTo("OUT");

        at(THU, "23:59");
        assertThat(punch(early, "OUT")).isEqualTo("200");
        TodayView done = self.today(tenant, early);
        assertThat(done.nextDirection()).isNull();
        assertThat(done.blockCode()).isEqualTo("ALREADY_OUT");

        at(THU.plusDays(1), "00:00");
        aggregation.closeDay(tenant, THU);
        flush();
        assertThat(dayColumn(onTime, THU, "missing")).isEqualTo("OUT");
        assertThat(dayColumn(early, THU, "missing")).isNull();
    }

    @Test
    void anOutClosingTimeSetByTheCompanyIsEnforced() throws Exception {
        at(THU, "07:00");
        saveSettings(null, 20 * 60);
        assertThat(punch(teacher, "IN")).isEqualTo("200");
        at(THU, "20:01");

        assertThat(punch(teacher, "OUT"))
                .isEqualTo("422 OUTSIDE_PUNCH_WINDOW Đã hết giờ chấm ra (đóng lúc 20:00), liên hệ Phòng đào tạo");
        assertThat(self.today(tenant, teacher).blockCode()).isEqualTo("WINDOW_CLOSED");
    }

    @Test
    void saturdayIsHalfAUnitAndAQuarterWithAMissingPunch() throws Exception {
        String half = colleague("half");
        at(SAT, "07:50");
        assertThat(punch(teacher, "IN")).isEqualTo("200");
        assertThat(punch(half, "IN")).isEqualTo("200");
        at(SAT, "12:00");
        assertThat(punch(teacher, "OUT")).isEqualTo("200");
        at(SAT.plusDays(1), "01:00");
        aggregation.closeDay(tenant, SAT);
        flush();

        assertThat((BigDecimal) dayColumn(teacher, SAT, "work_units")).isEqualByComparingTo("0.5");
        assertThat((BigDecimal) dayColumn(half, SAT, "work_units")).isEqualByComparingTo("0.25");
        assertThat(self.month(tenant, half, YearMonth.of(2026, 11)).actualUnits()).isEqualByComparingTo("0.25");
    }

    @Test
    void aSwitchedOffSaturdayShiftMeansNoShiftEvenWithASchoolSaturdayShift() throws Exception {
        legacyShift(root, "08:00", "12:00", List.of(6));
        at(THU, "09:00");
        switchOffSaturday();
        assertThat(saturdays.saturdayModes(tenant, "2026-11")).filteredOn(v -> v.date().equals(SAT))
                .singleElement().satisfies(v -> {
                    assertThat(v.working()).isFalse();
                    assertThat(v.shiftStart()).isNull();
                });
        assertThat(saturdays.saturdayModes(tenant, "2026-11")).filteredOn(v -> v.date().equals(LocalDate.of(2026, 11, 7)))
                .singleElement().satisfies(v -> assertThat(v.working()).isTrue());

        at(SAT, "08:00");
        assertThat(punch(teacher, "IN")).isEqualTo("422 NO_SHIFT Hôm nay không có ca làm việc");
        assertThat(self.today(tenant, teacher).blockCode()).isEqualTo("NO_SHIFT");
        assertThat(self.today(tenant, teacher).nextDirection()).isNull();
    }

    @Test
    void oneActiveShiftPerWeekday_onAddEditAndReEnable() {
        at(THU, "09:00");
        assertRefused(() -> companyShift("Ca mới", "13:00", "17:00", "0.5", List.of(6)), "SHIFT_OVERLAP")
                .isEqualTo("Trùng thứ 7 với \"Ca thứ 7\"");
        assertRefused(() -> save(weekShift, "Ca hành chính", "08:00", "17:00", "1", List.of(1, 2, 3, 4, 5, 6), true),
                "SHIFT_OVERLAP")
                .isEqualTo("Trùng thứ 7 với \"Ca thứ 7\"");

        switchOffSaturday();
        companyShift("Ca thứ 7 mới", "08:00", "11:00", "0.5", List.of(6));

        assertRefused(this::switchOnSaturday, "SHIFT_OVERLAP")
                .isEqualTo("Trùng thứ 7 với \"Ca thứ 7 mới\"");
    }

    @Test
    void aReplacedCompanyShiftLeavesTheSettingsListButStillDecidesItsPastDays() {
        at(THU, "09:00");
        save(weekShift, "Ca hành chính", "09:00", "17:00", "1", List.of(1, 2, 3, 4, 5), true);
        switchOffSaturday();
        // only switched off: still listed, so it can be turned on again
        assertThat(companySettings.companySettings(tenant, SchoolScope.TENANT).shifts()).hasSize(2);
        switchOnSaturday();
        flush();

        assertThat(companySettings.companySettings(tenant, SchoolScope.TENANT).shifts())
                .extracting(s -> s.name() + " " + s.startTime() + " " + s.active())
                .containsExactlyInAnyOrder("Ca hành chính 09:00 true", "Ca thứ 7 08:00 true");
        assertThat(context.shiftFor(tenant, root, THU.minusDays(1)).orElseThrow().getStartTime())
                .isEqualTo(LocalTime.of(8, 0));
        for (String replaced : List.of(weekShift, saturdayShift)) {
            assertReplaced(() -> save(replaced, "Ca hành chính", "10:00", "17:00", "1", List.of(7), true));
            assertReplaced(() -> siteShifts.deleteShift(tenant, "pdt", replaced));
        }
    }

    @Test
    void switchingOffAfterSomeonePunchedTakesEffectTomorrow() throws Exception {
        at(THU, "07:50");
        assertThat(punch(teacher, "IN")).isEqualTo("200");

        assertThat(switchOffWeek()).isFalse();

        at(THU, "17:00");
        assertThat(punch(teacher, "OUT")).isEqualTo("200");
        assertThat((BigDecimal) dayColumn(teacher, THU, "work_units")).isEqualByComparingTo("1");
        at(THU.plusDays(1), "07:50");
        assertThat(punch(teacher, "IN")).startsWith("422 NO_SHIFT");
    }

    @Test
    void aHolidayNextWeekLeavesTheOtherDaysAlone() throws Exception {
        at(THU, "07:00");
        holidays.createHoliday(tenant, "pdt", new HolidayCommand(THU.plusDays(7), null, "Nghỉ", HolidayKind.values()[0],
                HolidayPayMode.PAID, HolidayTeachingAction.CANCEL, true));

        assertThat(punch(teacher, "IN")).isEqualTo("200");
        at(THU.plusDays(1), "07:00");
        assertThat(punch(teacher, "IN")).isEqualTo("200");
    }

    @Test
    void rebuildingDaysBeforeTheCompanyRuleGivesTheSameRows() {
        String tenantSchool = unit("old", root);
        jdbc.update("update user_access_scopes set education_unit_id = ? where user_id = ?", tenantSchool, teacher);
        at(LocalDate.of(2026, 10, 1), "09:00");
        legacyShift(tenantSchool, "07:30", "11:30", List.of(1, 2, 3, 4, 5));
        LocalDate monday = LocalDate.of(2026, 10, 5);
        punch(tenant, tenantSchool, teacher, "IN", instant(monday, "07:40"), "VALID");
        punch(tenant, tenantSchool, teacher, "OUT", instant(monday, "11:30"), "VALID");
        String unlisted = tenant + "-nv";
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values (?, ?, ?, 'Anh Ba', 'active', now(), now())", unlisted, tenant, unlisted + "@example.test");
        jdbc.update("insert into user_roles (user_id, role_id) values (?, 'role_lms_teacher')", unlisted);
        legacyShift(root, "07:30", "11:30", List.of(1, 2, 3, 4, 5));
        at(THU, "09:00");

        aggregation.closeMonth(tenant, tenantSchool, YearMonth.of(2026, 10));
        aggregation.closeMonth(tenant, root, YearMonth.of(2026, 10));
        aggregation.recompute(tenant, teacher, monday);
        flush();

        assertThat((BigDecimal) dayColumn(teacher, monday, "work_units")).isEqualByComparingTo("1");
        assertThat(dayColumn(teacher, monday, "late_minutes")).isEqualTo(10);
        assertThat(jdbc.queryForObject("select count(*) from tk_days where user_id = ?", Integer.class, unlisted))
                .isZero();

        switchOffWeek();
        switchOffSaturday();
        aggregation.recompute(tenant, teacher, monday);
        flush();
        assertThat(dayColumn(teacher, monday, "late_minutes")).isEqualTo(10);
        assertThat(self.today(tenant, teacher).shift()).isNull();
    }

    @Test
    void saturdayLeaveIsHalfADayAndCannotBeSplit() {
        at(THU, "09:00");

        assertThat(requestService.previewLeave(tenant, teacher, SAT, SAT, DayPart.FULL, LeaveKind.ANNUAL).days())
                .isEqualByComparingTo("0.5");
        assertThat(requestService.previewLeave(tenant, teacher, THU.plusDays(1), SAT, DayPart.FULL, LeaveKind.ANNUAL)
                .days()).isEqualByComparingTo("1.5");
        assertThatThrownBy(() -> requestService.previewLeave(tenant, teacher, SAT, SAT, DayPart.AM, LeaveKind.ANNUAL))
                .isInstanceOfSatisfying(TimekeepingException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SHIFT_NOT_SPLITTABLE"));
    }

    @Test
    void theMonthSheetCountsASaturdayAsHalfADayEverywhere() {
        String absent = colleague("absent");
        String onLeave = colleague("onleave");
        LocalDate absentSaturday = SAT;
        LocalDate leaveSaturday = SAT.plusWeeks(1);
        at(THU, "09:00");
        BigDecimal before = leaveBalance.annualBalance(tenant, onLeave, 2026);
        // days as a submit stores them; read first, so JPA never caches the row before the update
        BigDecimal days = requestService.previewLeave(tenant, onLeave, leaveSaturday, leaveSaturday, DayPart.FULL,
                LeaveKind.ANNUAL).days();
        jdbc.update("update tk_requests set days = ? where id = ?", days,
                request(tenant, root, onLeave, "LEAVE", "ANNUAL", leaveSaturday, leaveSaturday, "APPROVED"));
        for (LocalDate d = LocalDate.of(2026, 11, 2); d.getMonthValue() == 11; d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            String end = d.getDayOfWeek() == DayOfWeek.SATURDAY ? "12:00" : "17:00";
            for (String user : List.of(teacher, absent, onLeave)) {
                if (user.equals(absent) && d.equals(absentSaturday)
                        || user.equals(onLeave) && d.equals(leaveSaturday)) continue;
                punch(tenant, root, user, "IN", instant(d, "08:00"), "VALID");
                punch(tenant, root, user, "OUT", instant(d, end), "VALID");
            }
        }
        at(LocalDate.of(2026, 12, 1), "00:30");
        aggregation.closeMonth(tenant, root, YearMonth.of(2026, 11));
        flush();

        Timesheet sheet = sheets.timesheet(tenant, root, "2026-11", null, null, 0, 50);
        Map<String, TimesheetRow> rows = sheet.rows().stream()
                .collect(Collectors.toMap(TimesheetRow::userId, Function.identity()));
        // 21 weekdays and 4 Saturdays
        assertThat(sheet.standardDays()).isEqualTo(25);
        assertThat(sheet.standardUnits()).isEqualByComparingTo("23")
                .isEqualTo(self.month(tenant, teacher, YearMonth.of(2026, 11)).standardUnits());
        assertThat(rows.get(teacher).work()).isEqualByComparingTo(sheet.standardUnits());
        assertThat(rows.get(absent).kpKc()).isEqualByComparingTo("0.5");
        assertThat(rows.get(onLeave).leave()).isEqualByComparingTo("0.5")
                .isEqualByComparingTo(before.subtract(leaveBalance.annualBalance(tenant, onLeave, 2026)));

        TimesheetAll all = sheets.all(tenant, SchoolScope.TENANT, "2026-11", null, null);
        assertThat(all.schools()).singleElement()
                .satisfies(s -> assertThat(s.standardUnits()).isEqualTo(sheet.standardUnits()));
        assertThat(all.rows()).hasSize(3).allSatisfy(row -> {
            TimesheetRow one = rows.get(row.userId());
            assertThat(List.of(row.work(), row.leave(), row.kpKc())).isEqualTo(List.of(one.work(), one.leave(), one.kpKc()));
            assertThat(row.schools()).singleElement().satisfies(part -> assertThat(
                    List.of(part.work(), part.leave(), part.kpKc())).isEqualTo(List.of(one.work(), one.leave(), one.kpKc())));
        });
    }

    @Test
    void companySettingsAreForTenantWideManagersAndRefuseAStaleSave() throws Exception {
        at(THU, "09:00");
        for (var request : List.of(get(ADMIN + "/company-settings"),
                put(ADMIN + "/company-settings").contentType("application/json").content("{}"),
                post(ADMIN + "/shifts").contentType("application/json").content(
                        "{\"name\":\"X\",\"startTime\":\"08:00\",\"endTime\":\"12:00\",\"weekdays\":[7]}"))) {
            assertThat(send(manager(request, root))).startsWith("403");
        }

        String body = send(manager(get(ADMIN + "/company-settings"), "*"));
        String updatedAt = JsonPath.read(body.substring(4), "$.data.policy.updatedAt");
        assertThat((List<?>) JsonPath.read(body.substring(4), "$.data.shifts")).hasSize(2);
        String save = "{\"lateToleranceMin\":10,\"expectedUpdatedAt\":\"" + updatedAt + "\"}";
        String first = send(manager(put(ADMIN + "/company-settings").contentType("application/json").content(save), "*"));
        assertThat(first).startsWith("200");
        assertThat((Integer) JsonPath.read(first.substring(4), "$.data.policy.lateToleranceMin")).isEqualTo(10);
        assertThat((String) JsonPath.read(first.substring(4), "$.data.policy.effectiveFrom")).isEqualTo("2026-11-12");

        assertThat(send(manager(put(ADMIN + "/company-settings").contentType("application/json").content(save), "*")))
                .startsWith("409").contains("STALE_SETTINGS");
        // the schools' list is unchanged by the company rows
        assertThat((List<?>) JsonPath.read(send(manager(get(ADMIN + "/shifts"), "*")).substring(4), "$.data")).isEmpty();
    }

    @Test
    void theOutCloseMustBeAfterEveryShiftEnd() {
        at(THU, "09:00");
        assertThatThrownBy(() -> saveSettings(null, 17 * 60)).isInstanceOfSatisfying(TimekeepingException.class,
                e -> assertThat(e.getMessage()).contains("Ca hành chính"));
    }

    @Test
    void theStandardWorkloadLeavesOutTheSaturdaysAShiftWasSwitchedOff() {
        at(LocalDate.of(2026, 11, 10), "09:00");
        switchOffSaturday();
        at(LocalDate.of(2026, 11, 24), "09:00");
        switchOnSaturday();
        flush();

        Timesheet sheet = sheets.timesheet(tenant, root, "2026-11", null, null, 0, 50);

        // 21 weekdays and the Saturdays 07 and 28
        assertThat(sheet.standardDays()).isEqualTo(23);
        assertThat(sheet.standardUnits()).isEqualByComparingTo("22")
                .isEqualTo(self.month(tenant, teacher, YearMonth.of(2026, 11)).standardUnits());
    }

    @Test
    void theMonthTheCompanyRuleStartsHasOneStandardForEverySchool() {
        tenant += "d";
        teacher = tenant + "-gv";
        at(LocalDate.of(2026, 10, 1), "09:00");
        root = unit("root", null);
        teacher(tenant, teacher, root, "Cô Lan");
        String school = unit("old", root);
        String old = colleague("old");
        jdbc.update("update user_access_scopes set education_unit_id = ? where user_id = ?", school, old);
        legacyShift(school, "07:30", "11:30", List.of(1, 2, 3, 4, 5, 6, 7));
        at(LocalDate.of(2026, 12, 25), "09:00");
        companyShift("Ca hành chính", "08:00", "17:00", "1", List.of(1, 2, 3, 4, 5));
        companyShift("Ca thứ 7", "08:00", "12:00", "0.5", List.of(6));
        flush();

        for (var one : Map.of(root, teacher, school, old).entrySet()) {
            Timesheet sheet = sheets.timesheet(tenant, one.getKey(), "2026-12", null, null, 0, 50);
            assertThat(sheet.standardDays()).isEqualTo(27);
            assertThat(sheet.standardUnits()).isEqualByComparingTo("25")
                    .isEqualTo(self.month(tenant, one.getValue(), YearMonth.of(2026, 12)).standardUnits());
        }
    }

    @Test
    void aHolidayBeforeTheCompanyRuleKeepsTheLeaveItWasCoveredBy() {
        tenant += "p";
        teacher = tenant + "-gv";
        LocalDate holiday = LocalDate.of(2026, 11, 20);
        at(LocalDate.of(2026, 10, 1), "09:00");
        root = unit("root", null);
        teacher(tenant, teacher, root, "Cô Lan");
        legacyShift(root, "07:30", "11:30", List.of(1, 2, 3, 4, 5));
        jdbc.update("insert into tk_policies (id, tenant_id, school_id, effective_from, annual_leave_days)"
                + " values (?, ?, ?, '2026-01-01', 15)", UUID.randomUUID().toString(), tenant, root);
        jdbc.update("update tk_requests set days = 12 where id = ?", request(tenant, root, teacher, "LEAVE", "ANNUAL",
                LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 17), "APPROVED"));
        jdbc.update("insert into tk_holidays (id, tenant_id, holiday_date, name, kind, pay_mode, teaching_action)"
                + " values (?, ?, ?, 'Nghỉ', 'COMPANY', 'ANNUAL_LEAVE', 'CANCEL')", UUID.randomUUID().toString(),
                tenant, java.sql.Date.valueOf(holiday));
        at(LocalDate.of(2026, 12, 1), "09:00");
        companyShift("Ca hành chính", "08:00", "17:00", "1", List.of(1, 2, 3, 4, 5));
        saveSettings(null, null);

        aggregation.recompute(tenant, teacher, holiday);

        assertThat(dayColumn(teacher, holiday, "status")).isEqualTo("LEAVE");
        // the year's balance follows the policy of 31/12: 12 - 12 - the holiday
        assertThat(leaveBalance.annualBalance(tenant, teacher, 2026)).isEqualByComparingTo("-1");
    }

    @Test
    void switchingACompanyShiftOffKeepsTodayWhenPunchesCarryNoCompanyShift() {
        at(THU, "12:00");
        punch(tenant, root, teacher, "IN", instant(THU, "08:00"), "VALID");
        punch(tenant, root, teacher, "OUT", instant(THU, "11:30"), "VALID");

        switchOffWeek();
        aggregation.recompute(tenant, teacher, THU);

        assertThat((BigDecimal) dayColumn(teacher, THU, "work_units")).isEqualByComparingTo("1");
    }

    @Test
    void aReplacedSchoolShiftIsNotListed() {
        at(LocalDate.of(2026, 10, 1), "09:00");
        String school = unit("list", root);
        legacyShift(school, "07:30", "11:30", List.of(1, 2, 3, 4, 5));
        String old = siteShifts.shifts(tenant, school).getFirst().id();
        jdbc.update("insert into tk_days (id, tenant_id, school_id, user_id, work_date, status, shift_id)"
                + " values (?, ?, ?, ?, '2026-10-01', 'FULL', ?)", UUID.randomUUID().toString(), tenant, school,
                teacher, old);
        String successor = siteShifts.saveShift(tenant, "pdt", old, new ShiftCommand(school, "Ca mới",
                LocalTime.parse("08:00"), LocalTime.parse("11:30"), BigDecimal.ONE, List.of(1, 2, 3, 4, 5), true)).id();

        assertThat(siteShifts.shifts(tenant, school)).extracting(s -> s.id()).containsExactly(successor);
        assertThat(siteShifts.shifts(tenant, null)).extracting(s -> s.id()).containsExactly(successor);

        // switched off without a successor: still listed
        siteShifts.saveShift(tenant, "pdt", successor, new ShiftCommand(school, "Ca mới", LocalTime.parse("08:00"),
                LocalTime.parse("11:30"), BigDecimal.ONE, List.of(1, 2, 3, 4, 5), false));
        assertThat(siteShifts.shifts(tenant, school)).extracting(s -> s.id()).containsExactly(successor);
    }

    @Test
    void theDaysOffCalendarShowsTheSundaysACompanyShiftRanOn() {
        at(LocalDate.of(2026, 10, 1), "09:00");
        legacyShift(unit("week", root), "07:30", "11:30", List.of(7));
        // before the company rule starts a school's Sunday shift adds nothing
        assertThat(saturdays.saturdayModes(tenant, "2026-10")).allSatisfy(
                v -> assertThat(v.date().getDayOfWeek()).isEqualTo(DayOfWeek.SATURDAY));
        at(LocalDate.of(2026, 11, 5), "09:00");
        String sunday = companyShift("Ca chủ nhật", "08:00", "11:00", "0.5", List.of(7));
        at(LocalDate.of(2026, 11, 18), "09:00");
        switchOff(sunday, "Ca chủ nhật", "08:00", "11:00", "0.5", List.of(7));

        var days = saturdays.saturdayModes(tenant, "2026-11");

        assertThat(days).filteredOn(v -> v.date().getDayOfWeek() == DayOfWeek.SUNDAY)
                .extracting(v -> v.date().getDayOfMonth() + " " + v.mode() + " " + v.working() + " " + v.shiftStart())
                .containsExactly("8 null true 08:00", "15 null true 08:00");
        assertThat(days).extracting(v -> v.date().getDayOfMonth()).containsExactly(7, 8, 14, 15, 21, 28);
        assertThatThrownBy(() -> saturdays.setSaturdayMode(tenant, "pdt", LocalDate.of(2026, 11, 8), SaturdayMode.WFH))
                .isInstanceOfSatisfying(TimekeepingException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SATURDAY_MODE_NOT_SATURDAY"));
    }

    /** Seven same-typed fields go through one setter: each must land in its own column, on both paths. */
    @Test
    void bothPolicySavesKeepTheSevenNumbersApartAndDropLaterVersions() {
        at(THU, "09:00");
        String school = unit("seven", root);
        for (String scope : new String[] {null, school}) {
            jdbc.update("insert into tk_policies (id, tenant_id, school_id, effective_from) values (?, ?, ?, '2026-12-01')",
                    UUID.randomUUID().toString(), tenant, scope);
        }
        OffsetDateTime expected = companySettings.companySettings(tenant, SchoolScope.TENANT).policy().updatedAt();

        var company = companySettings.saveCompanySettings(tenant, SchoolScope.TENANT, "pdt",
                new CompanySettingsCommand(1, 2, 3, 4, 5, 6, 7, null, null, null, null, expected)).policy();
        var own = config.savePolicy(tenant, "pdt", school,
                new PolicyCommand(1, 2, null, null, 3, 4, 5, 6, 7, null));
        flush();

        assertThat(List.of(company.lateToleranceMin(), company.lateBlockMin(), company.explanationsPerMonth(),
                company.explanationWindowDays(), company.annualLeaveDays(), company.seniorityStepYears(),
                company.lockDayOfMonth())).containsExactly(1, 2, 3, 4, 5, 6, 7);
        assertThat(List.of(own.lateToleranceMin(), own.lateBlockMin(), own.explanationsPerMonth(),
                own.explanationWindowDays(), own.annualLeaveDays(), own.seniorityStepYears(), own.lockDayOfMonth()))
                .containsExactly(1, 2, 3, 4, 5, 6, 7);
        assertThat(jdbc.queryForObject("select count(*) from tk_policies where tenant_id = ?"
                + " and effective_from > '2026-11-12'", Integer.class, tenant)).isZero();
    }

    @Test
    void aSentReminderMustFallInsideThePunchWindowOfEveryShift() {
        at(THU, "09:00");
        // the Saturday shift is 08:00-12:00: IN closes 240 minutes after its start
        assertRefused(() -> saveReminders(240, null, null), "OUT_OF_RANGE").contains("Số phút nhắc chấm vào", "Ca thứ 7");
        // 17:00 + 420 minutes is the OUT close at 24:00
        assertRefused(() -> saveReminders(null, 420, null), "OUT_OF_RANGE").contains("Số phút nhắc chấm ra", "Ca hành chính");
        saveReminders(239, 419, null);
        // a kept value is not refused: the admin may not see that field
        saveReminders(null, null, 23 * 60);
        assertThat(companySettings.companySettings(tenant, SchoolScope.TENANT).policy().outRemindAfterEndMin()).isEqualTo(419);
    }

    @Test
    void anotherTenantKeepsItsSchoolRules() {
        String other = tenant + "x";
        String school = other + "-s";
        insertUnit(other, school, null);
        String user = other + "-gv";
        teacher(other, user, school, "Cô Hoa");
        at(THU, "07:00");

        assertThat(self.today(other, user).shift()).isNull();
    }

    @Test
    void aSchoolPolicySaveAppliesTodayAndDropsLaterVersions() {
        at(THU, "09:00");
        jdbc.update("insert into tk_policies (id, tenant_id, school_id, effective_from) values (?, ?, ?, '2026-12-01')",
                UUID.randomUUID().toString(), tenant, root);

        var saved = config.savePolicy(tenant, "pdt", root,
                new PolicyCommand(7, null, null, null, null, null, null, null, null, null));

        flush();
        assertThat(saved.effectiveFrom()).isEqualTo(THU);
        assertThat(jdbc.queryForObject("select count(*) from tk_policies where school_id = ?", Integer.class, root))
                .isEqualTo(1);
    }

    /** The seed must not be filtered away by FORCE RLS when the migration role cannot bypass it. */
    @Test
    void theMigrationSeedsEveryTenantUnderRowLevelSecurity() throws Exception {
        String fresh = tenant + "seed";
        String school = fresh + "-s";
        insertUnit(fresh, school, null);
        String sql = Files.readString(Path.of(
                "src/main/resources/db/migration/postgres/V257__company_timekeeping_rule.sql"));
        String seed = sql.substring(sql.indexOf("SELECT set_config")).replaceAll("(?m)^--.*$", "");
        jdbc.execute("create role seed_check nobypassrls");
        jdbc.execute("grant select, insert on education_units, tk_shifts, tk_policies to seed_check");
        jdbc.execute("set local role seed_check");
        for (int run = 0; run < 2; run++) {
            for (String statement : seed.split(";")) {
                if (!statement.isBlank()) jdbc.execute(statement);
            }
        }
        jdbc.execute("reset role");

        assertThat(jdbc.queryForList("select name || ' ' || start_time || '-' || end_time || ' ' || work_units from"
                + " tk_shifts where tenant_id = ? and school_id is null order by name", String.class, fresh))
                .containsExactly("Ca hành chính 08:00:00-17:00:00 1.0", "Ca thứ 7 08:00:00-12:00:00 0.5");
        assertThat(jdbc.queryForMap("select lock_day_of_month, late_tolerance_min, out_closes_at_min,"
                + " in_opens_before_min from tk_policies where tenant_id = ?", fresh))
                .containsEntry("lock_day_of_month", 1).containsEntry("late_tolerance_min", 5)
                .containsEntry("out_closes_at_min", 1440).containsEntry("in_opens_before_min", 120);
    }

    // ---- helpers

    private void at(LocalDate date, String time) {
        Instant now = instant(date, time);
        lenient().when(clock.instant()).thenReturn(now);
        lenient().when(clock.getZone()).thenReturn(VN);
        lenient().doAnswer(call -> Clock.fixed(now, call.getArgument(0))).when(clock).withZone(any());
    }

    private static Instant instant(LocalDate date, String time) {
        return LocalDateTime.of(date, LocalTime.parse(time)).atZone(VN).toInstant();
    }

    private String unit(String key, String parent) {
        return insertUnit(tenant, tenant + "-" + key, parent);
    }

    private String insertUnit(String owner, String id, String parent) {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, parent_id, created_at,"
                + " updated_at) values (?, ?, ?, ?, 'school', 'active', ?, now(), now())", id, owner, id, id, parent);
        return id;
    }

    private String colleague(String key) {
        String id = tenant + "-" + key;
        teacher(tenant, id, root, key);
        return id;
    }

    private String companyShift(String name, String start, String end, String units, List<Integer> weekdays) {
        return siteShifts.saveShift(tenant, "pdt", null, new ShiftCommand(null, name, LocalTime.parse(start),
                LocalTime.parse(end), new BigDecimal(units), weekdays, true)).id();
    }

    private boolean save(String id, String name, String start, String end, String units, List<Integer> weekdays,
            boolean active) {
        return siteShifts.saveShift(tenant, "pdt", id, new ShiftCommand(null, name, LocalTime.parse(start),
                LocalTime.parse(end), new BigDecimal(units), weekdays, active)).active();
    }

    private boolean switchOff(String id, String name, String start, String end, String units, List<Integer> weekdays) {
        return save(id, name, start, end, units, weekdays, false);
    }

    private void legacyShift(String school, String start, String end, List<Integer> weekdays) {
        siteShifts.saveShift(tenant, "pdt", null, new ShiftCommand(school, "Ca cơ sở", LocalTime.parse(start),
                LocalTime.parse(end), BigDecimal.ONE, weekdays, true));
    }

    private boolean switchOffWeek() {
        return switchOff(weekShift, "Ca hành chính", "08:00", "17:00", "1", List.of(1, 2, 3, 4, 5));
    }

    private void switchOffSaturday() {
        switchOff(saturdayShift, "Ca thứ 7", "08:00", "12:00", "0.5", List.of(6));
    }

    private void switchOnSaturday() {
        save(saturdayShift, "Ca thứ 7", "08:00", "12:00", "0.5", List.of(6), true);
    }

    private void saveSettings(Integer tolerance, Integer outClosesAtMin) {
        saveSettings(tolerance, outClosesAtMin, null, null);
    }

    private void saveReminders(Integer in, Integer out, Integer outClosesAtMin) {
        saveSettings(null, outClosesAtMin, in, out);
    }

    private void saveSettings(Integer tolerance, Integer outClosesAtMin, Integer remindIn, Integer remindOut) {
        OffsetDateTime expected = companySettings.companySettings(tenant, SchoolScope.TENANT).policy().updatedAt();
        companySettings.saveCompanySettings(tenant, SchoolScope.TENANT, "pdt", new CompanySettingsCommand(tolerance,
                null, null, null, null, null, null, null, outClosesAtMin, remindIn, remindOut, expected));
    }

    /** The call is refused with {@code code}; returns an assertion on its message. */
    private static org.assertj.core.api.AbstractStringAssert<?> assertRefused(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        TimekeepingException refused = catchThrowableOfType(TimekeepingException.class, call);
        assertThat(refused).isNotNull();
        assertThat(refused.getCode()).isEqualTo(code);
        return assertThat(refused.getMessage());
    }

    private void assertReplaced(org.assertj.core.api.ThrowableAssert.ThrowingCallable write) {
        assertRefused(write, "SHIFT_REPLACED").isEqualTo("Ca này đã được thay bằng bản mới, tải lại danh sách");
    }

    private Object dayColumn(String user, LocalDate date, String column) {
        flush();
        return jdbc.queryForObject("select " + column + " from tk_days where user_id = ? and work_date = ?",
                Object.class, user, java.sql.Date.valueOf(date));
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B manager(B request, String schools) {
        return request.header("X-Tenant-ID", tenant).header("X-User-ID", teacher).header("X-Roles", "lms.instructor")
                .header("X-Permissions", "timekeeping.manage,timekeeping.read")
                .header("X-Managed-EducationUnit-IDs", schools);
    }

    private String send(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        var response = mvc.perform(request).andReturn().getResponse();
        response.setCharacterEncoding("UTF-8");
        return response.getStatus() + " " + response.getContentAsString();
    }

    /** "200", or "status CODE message" as the API answers. */
    private String punch(String user, String direction) throws Exception {
        var request = multipart(ME + "/punches");
        request.param("direction", direction);
        request.header("Idempotency-Key", UUID.randomUUID().toString());
        request.header("X-Tenant-ID", tenant).header("X-User-ID", user).header("X-Roles", "lms.instructor")
                .header("X-Permissions", "timekeeping.self");
        var response = mvc.perform(request).andReturn().getResponse();
        response.setCharacterEncoding("UTF-8");
        String body = response.getContentAsString();
        if (response.getStatus() == 200) return "200";
        return response.getStatus() + " " + JsonPath.read(body, "$.errors") + " " + JsonPath.read(body, "$.message");
    }
}
