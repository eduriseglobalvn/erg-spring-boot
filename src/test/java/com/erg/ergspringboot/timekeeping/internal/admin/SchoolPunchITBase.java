package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRow;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchToday;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.CompanySettingsCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.me.SelfViewService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchService;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchReminderJob;
import com.erg.ergspringboot.timekeeping.internal.school.SchoolPunchService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** One person, u1, who teaches at school A on Thursday 12/11/2026, 14:00–15:30, with the punch helpers. */
abstract class SchoolPunchITBase extends AdminITBase {

    protected static final LocalDate THU = TODAY;

    protected static final String THU_SLOT = "4-PM-6";

    /** Metres of latitude, for points at a known distance from the site. */
    protected static final double DEG_PER_M = 1 / 111_194.93;

    @Autowired protected SchoolAssignmentService assignments;

    @Autowired protected SchoolPunchService punches;

    @Autowired protected SchoolPunchReminderJob job;

    @Autowired protected CompanySettingsService companySettings;

    @Autowired protected SelfViewService self;

    @Autowired protected PunchService dayPunches;

    @Autowired protected org.springframework.test.web.servlet.MockMvc mvc;

    @Autowired protected com.erg.ergspringboot.timekeeping.internal.school.SchoolTrackingService tracking;

    @MockitoBean protected TeachingPeriodReadPort timetable;

    @MockitoBean protected Clock clock;

    protected final List<TeachingPeriod> events = new ArrayList<>();

    protected String t;

    protected String a;

    protected String b;

    protected String u;

    protected String admin;

    protected String siteA;

    @BeforeEach
    void seed() {
        t = "tksp-" + UUID.randomUUID().toString().substring(0, 8);
        a = t + "-A";
        b = t + "-B";
        u = t + "-u1";
        admin = t + "-admin";
        siteA = t + "-siteA";
        for (String school : List.of(a, b)) {
            school(t, school, "Trường " + school);
        }
        site(t, a, siteA, 100);
        teacher(t, u, a, "Người A");
        events.clear();
        for (LocalDate week = THU; week.isBefore(THU.plusDays(35)); week = week.plusWeeks(1)) {
            events.add(period(u, a, week, "14:00", "15:30", 6, 2));
        }
        stubTimetable(timetable, events);
        at(THU, "07:00");
    }

    protected void at(LocalDate date, String time) {
        setClock(clock, instant(date, time));
    }

    protected SchoolAssignment assign() {
        return assign(a, THU_SLOT);
    }

    protected SchoolAssignment assign(String school, String... slots) {
        SchoolAssignment created = assignments.create(t, SchoolScope.TENANT, admin,
                new SchoolAssignmentCommand(u, school, List.of(slots), THU, THU.plusDays(28)));
        flush();
        return created;
    }

    protected static SchoolPunchCommand command(String school, PunchDirection direction, double metresNorth,
            double accuracy) {
        return new SchoolPunchCommand(school, direction, 10.7 + metresNorth * DEG_PER_M, 106.6, accuracy, false);
    }

    protected SchoolPunchResult punch(PunchDirection direction) {
        SchoolPunchResult result = punches.punch(t, u, UUID.randomUUID().toString(), command(a, direction, 0, 10));
        flush();
        return result;
    }

    protected void refused(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(TimekeepingException.class,
                e -> assertThat(e.getCode()).isEqualTo(code));
    }

    protected List<SchoolPunchToday> today() {
        return self.today(t, u).schoolPunches();
    }

    protected List<SchoolPunchRow> rows() {
        return tracking.tracking(t, SchoolScope.TENANT, THU, null);
    }

    protected int count() {
        flush();
        return jdbc.queryForObject("select count(*) from tk_school_punches where tenant_id = ?", Integer.class, t);
    }

    protected void saveTimes(String tenant, Integer opens, Integer remind, Integer closes) {
        // the test is one transaction: forget what a refused save left changed in memory, as its rollback would
        entityManager.clear();
        var expected = companySettings.companySettings(tenant, SchoolScope.TENANT).policy().updatedAt();
        companySettings.saveCompanySettings(tenant, SchoolScope.TENANT, admin, new CompanySettingsCommand(null, null,
                null, null, null, null, null, null, null, null, null, opens, remind, closes, expected));
        flush();
    }

    protected void saveTimes(Integer opens, Integer remind, Integer closes) {
        saveTimes(t, opens, remind, closes);
    }

    protected List<AdminSendRequest> sent() {
        clearInvocations(notifications);
        job.remindDue();
        ArgumentCaptor<AdminSendRequest> requests = ArgumentCaptor.forClass(AdminSendRequest.class);
        verify(notifications, atLeast(0)).send(org.mockito.ArgumentMatchers.eq(t), anyString(), requests.capture());
        return requests.getAllValues();
    }
}
