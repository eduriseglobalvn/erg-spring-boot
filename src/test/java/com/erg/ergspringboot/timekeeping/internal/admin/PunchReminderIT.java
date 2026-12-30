package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.me.SelfViewService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchReminderJob;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Issue 584: who is reminded of a missing punch and when, the same by push and in the app. */
class PunchReminderIT extends AdminITBase {

    private static final LocalDate THU = LocalDate.of(2026, 11, 12);
    private static final LocalDate SAT = LocalDate.of(2026, 11, 14);

    @Autowired SiteShiftConfigService siteShifts;
    @Autowired SelfViewService self;
    @Autowired PunchReminderJob job;
    @Autowired TodayDashboardService dashboard;
    @MockitoBean Clock clock;

    private String tenant;
    private String root;
    private String teacher;

    @BeforeEach
    void company() {
        tenant = "t584-" + UUID.randomUUID().toString().substring(0, 8);
        root = tenant + "-root";
        teacher = tenant + "-gv";
        at(LocalDate.of(2026, 11, 1), "09:00");
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, ?, ?, 'school', 'active', now(), now())", root, tenant, root, root);
        teacher(tenant, teacher, root, "Cô Lan");
        shift("Ca hành chính", "08:00", "17:00", List.of(1, 2, 3, 4, 5));
        shift("Ca thứ 7", "08:00", "12:00", List.of(6));
    }

    @Test
    void aMissingInIsRemindedFromNineForTwoHours() {
        at(THU, "08:55");
        assertThat(sent()).isEmpty();
        assertThat(reminder()).isNull();

        at(THU, "09:00");
        AdminSendRequest first = only();
        assertThat(first.idempotencyKey()).isEqualTo("tk-in:" + teacher + ":2026-11-12");
        assertThat(first.eventType()).isEqualTo("TIMEKEEPING_PUNCH_REMINDER");
        assertThat(first.title()).isEqualTo("Bạn chưa chấm vào");
        assertThat(first.bodyPreview()).isEqualTo("Ca hành chính bắt đầu lúc 08:00. Bấm để chấm công.");
        assertThat(first.actionUrl()).isEqualTo("/teacher/timekeeping");
        assertThat(first.priority()).isEqualTo("normal");
        assertThat(first.portal()).isEqualTo("lms");
        assertThat(first.userIds()).containsExactly(teacher);
        assertThat(first.data()).isEqualTo(Map.of("pushUrgency", "high", "pushOpen", "action",
                "pushExpiresAt", instant(THU, "11:00").toString()));
        assertThat(reminder()).isEqualTo(PunchDirection.IN);

        // the server was down at nine: the same message, the same key, the same expiry
        at(THU, "09:40");
        assertThat(only()).isEqualTo(first);

        at(THU, "11:00");
        assertThat(sent()).isEmpty();
        assertThat(reminder()).as("the popup stays while an IN can still be punched").isEqualTo(PunchDirection.IN);
        at(THU, "17:01");
        assertThat(reminder()).isNull();
    }

    @Test
    void aMissingOutIsRemindedAtNineteenAndNoLongerBeforeTheShiftEnds() {
        punch(tenant, root, teacher, "IN", instant(THU, "07:50"), "VALID");
        at(THU, "09:00");
        assertThat(sent()).isEmpty();
        assertThat(reminder()).isNull();
        at(THU, "16:50");
        assertThat(sent()).isEmpty();

        at(THU, "19:00");
        AdminSendRequest out = only();
        assertThat(out.idempotencyKey()).isEqualTo("tk-out:" + teacher + ":2026-11-12");
        assertThat(out.eventType()).isEqualTo("TIMEKEEPING_PUNCH_OUT_REMINDER");
        assertThat(out.title()).isEqualTo("Bạn chưa chấm ra");
        assertThat(out.bodyPreview()).isEqualTo("Ca hành chính kết thúc lúc 17:00. Bấm để chấm công.");
        assertThat(out.data()).containsEntry("pushExpiresAt", instant(THU, "21:00").toString());
        assertThat(reminder()).isEqualTo(PunchDirection.OUT);

        punch(tenant, root, teacher, "OUT", instant(THU, "19:01"), "VALID");
        at(THU, "19:05");
        assertThat(sent()).isEmpty();
        assertThat(reminder()).isNull();
    }

    @Test
    void someoneWhoNeverPunchedInIsNotAskedToPunchOut() {
        at(THU, "19:00");
        assertThat(sent()).isEmpty();
        assertThat(reminder()).isNull();
    }

    @Test
    void aRejectedInStillCountsAsMissing() {
        punch(tenant, root, teacher, "IN", instant(THU, "07:50"), "REJECTED");
        at(THU, "09:00");
        assertThat(only().title()).isEqualTo("Bạn chưa chấm vào");
        assertThat(reminder()).isEqualTo(PunchDirection.IN);
    }

    @Test
    void onSaturdayTheOutReminderComesAtTwo() {
        punch(tenant, root, teacher, "IN", instant(SAT, "07:50"), "VALID");
        at(SAT, "13:55");
        assertThat(sent()).isEmpty();
        at(SAT, "14:00");
        assertThat(only().bodyPreview()).isEqualTo("Ca thứ 7 kết thúc lúc 12:00. Bấm để chấm công.");
    }

    @Test
    void nobodyIsRemindedOnADayOffOrWithoutAShift() {
        at(SAT.plusDays(1), "09:00");
        assertThat(sent()).as("Sunday").isEmpty();
        jdbc.update("insert into tk_holidays (id, tenant_id, holiday_date, name) values (?, ?, ?, 'Nghỉ lễ')",
                UUID.randomUUID().toString(), tenant, java.sql.Date.valueOf(THU));
        at(THU, "09:00");
        assertThat(sent()).as("holiday").isEmpty();
        assertThat(reminder()).isNull();
    }

    @Test
    void theAdminCannotRemindAnyoneOnASaturdayOff() {
        jdbc.update("insert into tk_saturday_modes (id, tenant_id, work_date, mode) values (?, ?, ?, 'PAID_OFF')",
                UUID.randomUUID().toString(), tenant, java.sql.Date.valueOf(SAT));
        at(SAT, "09:00");

        assertThat(dashboard.today(tenant, root, SAT).people()).isNotEmpty().noneMatch(TodayPerson::canRemind);
        assertThat(dashboard.remind(tenant, SchoolScope.TENANT, "admin", List.of(teacher), null).skipped()).isEqualTo(1);
    }

    @Test
    void approvedLeaveAndBusinessTripsExcuseThePunch() {
        String away = tenant + "-ct";
        String pending = tenant + "-cho";
        teacher(tenant, away, root, "Thầy Nam");
        teacher(tenant, pending, root, "Cô Hoa");
        request(tenant, root, teacher, "LEAVE", "ANNUAL", THU, THU, "APPROVED");
        request(tenant, root, away, "BUSINESS", null, THU, THU, "APPROVED");
        request(tenant, root, pending, "LEAVE", "ANNUAL", THU, THU, "PENDING");
        at(THU, "09:00");
        assertThat(only().userIds()).as("only the undecided request").containsExactly(pending);
        assertThat(reminder()).isNull();
    }

    @Test
    void nobodyIsRemindedInALockedPeriod() {
        jdbc.update("insert into tk_period_locks (id, tenant_id, school_id, period, locked_at, locked_by)"
                + " values (?, ?, ?, '2026-11', now(), 'pdt')", UUID.randomUUID().toString(), tenant, root);
        at(THU, "09:00");
        assertThat(sent()).isEmpty();
        assertThat(reminder()).isNull();
    }

    @Test
    void oneFailedSendDoesNotStopTheOthers() {
        String other = tenant + "-ot";
        teacher(tenant, other, root, "Thầy Nam");
        doThrow(new IllegalStateException("boom")).when(notifications)
                .send(eq(tenant), anyString(), argThat(r -> r != null && r.userIds().contains(teacher)));
        at(THU, "09:00");
        assertThat(sent()).extracting(AdminSendRequest::userIds)
                .containsExactlyInAnyOrder(List.of(teacher), List.of(other));
    }

    // ---- helpers

    private PunchDirection reminder() {
        return self.today(tenant, teacher).reminder();
    }

    private AdminSendRequest only() {
        List<AdminSendRequest> sent = sent();
        assertThat(sent).hasSize(1);
        return sent.getFirst();
    }

    /** What one run of the job sends to this test's tenant. */
    private List<AdminSendRequest> sent() {
        clearInvocations(notifications);
        job.remindDue();
        ArgumentCaptor<AdminSendRequest> requests = ArgumentCaptor.forClass(AdminSendRequest.class);
        verify(notifications, atLeast(0)).send(eq(tenant), eq("system"), requests.capture());
        return requests.getAllValues();
    }

    private void shift(String name, String start, String end, List<Integer> weekdays) {
        siteShifts.saveShift(tenant, "pdt", null, new ShiftCommand(null, name, LocalTime.parse(start),
                LocalTime.parse(end), BigDecimal.ONE, weekdays, true));
    }

    private void at(LocalDate date, String time) {
        setClock(clock, instant(date, time));
    }
}
