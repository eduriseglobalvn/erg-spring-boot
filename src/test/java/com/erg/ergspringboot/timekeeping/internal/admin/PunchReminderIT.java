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

    @Test
    void anAdminWhoHoldsOnlyTheWildcardIsRemindedInAndOut() {
        String admin = admin("-qt", "role_super_admin");
        String scoped = tenant + "-qt2";
        user(scoped);
        assign(scoped, "role_super_admin", tenant, "expires_at", "null");
        at(THU, "09:00");
        assertThat(sent()).extracting(AdminSendRequest::userIds)
                .containsExactlyInAnyOrder(List.of(teacher), List.of(admin), List.of(scoped));
        assertThat(self.today(tenant, admin).reminder()).isEqualTo(PunchDirection.IN);
        assertThat(dashboard.today(tenant, root, THU).people()).extracting(TodayPerson::userId)
                .as("the reminder list only: the board gains nobody").containsExactly(teacher);

        punch(tenant, root, admin, "IN", instant(THU, "07:50"), "VALID");
        at(THU, "19:00");
        assertThat(sent()).singleElement().satisfies(r -> {
            assertThat(r.idempotencyKey()).isEqualTo("tk-out:" + admin + ":2026-11-12");
            assertThat(r.title()).isEqualTo("Bạn chưa chấm ra");
        });
        assertThat(self.today(tenant, admin).reminder()).isEqualTo(PunchDirection.OUT);
    }

    @Test
    void anAdminWhoAlsoTeachesGetsOneMessage() {
        jdbc.update("insert into user_roles (user_id, role_id) values (?, 'role_super_admin')", teacher);
        at(THU, "09:00");
        assertThat(only().userIds()).containsExactly(teacher);
    }

    @Test
    void anAdminIsNotRemindedWhenDisabledDeniedOrExcused() {
        jdbc.update("delete from user_roles where user_id = ?", teacher);
        String disabled = admin("-off", "role_super_admin");
        jdbc.update("update users set status = 'disabled' where id = ?", disabled);
        String away = admin("-nghi", "role_super_admin");
        request(tenant, root, away, "LEAVE", "ANNUAL", THU, THU, "APPROVED");
        for (String denied : List.of("*", "timekeeping.self")) {
            String barred = admin("-cam" + denied.length(), "role_super_admin");
            jdbc.update("insert into user_permissions (id, user_id, permission, grant_type) values (?, ?, ?, 'deny')",
                    barred, barred, denied);
        }
        // the punch API gives "*" its power only with the system role: without it this person cannot punch
        String role = tenant + "-role";
        wildcardRole(role);
        admin("-khac", role);
        employed(admin("-nghiviec", "role_super_admin"), "terminated_at", THU.minusDays(1));
        employed(admin("-chuavao", "role_super_admin"), "joined_at", THU.plusDays(1));

        at(THU, "09:00");
        assertThat(sent()).isEmpty();
    }

    @Test
    void anAdminIsNotRemindedOnAHolidayOrInALockedPeriod() {
        jdbc.update("delete from user_roles where user_id = ?", teacher);
        admin("-qt", "role_super_admin");
        jdbc.update("insert into tk_holidays (id, tenant_id, holiday_date, name) values (?, ?, ?, 'Nghỉ lễ')",
                UUID.randomUUID().toString(), tenant, java.sql.Date.valueOf(THU));
        at(THU, "09:00");
        assertThat(sent()).as("holiday").isEmpty();
        jdbc.update("insert into tk_period_locks (id, tenant_id, school_id, period, locked_at, locked_by)"
                + " values (?, ?, ?, '2026-11', now(), 'pdt')", UUID.randomUUID().toString(), tenant, root);
        at(THU.plusDays(1), "09:00");
        assertThat(sent()).as("locked").isEmpty();
    }

    /** The query asks for the system role and for "*" separately: each counts only while current, in this tenant. */
    @Test
    void anAdminNeedsTheRoleAndTheWildcardBothCurrentInThisTenant() {
        jdbc.update("delete from user_roles where user_id = ?", teacher);
        String star = tenant + "-star";
        wildcardRole(star);
        // the system role without its own "*" for this test, so that either half can be missing alone
        jdbc.update("delete from role_permissions where role_id = 'role_super_admin' and permission_id = 'perm_all'");
        try {
            List<String[]> gone = List.of(new String[] {tenant, "revoked_at", "now()"},
                    new String[] {tenant, "expires_at", "now() - interval '1 day'"},
                    new String[] {tenant + "-khac", "expires_at", "null"});
            for (int i = 0; i < gone.size(); i++) {
                String[] g = gone.get(i);
                assign(admin("-vaitro" + i, star), "role_super_admin", g[0], g[1], g[2]);
                assign(admin("-sao" + i, "role_super_admin"), star, g[0], g[1], g[2]);
            }
            String stranger = tenant + "-la";
            teacher(tenant + "-khac", stranger, root, "Quản trị nơi khác");
            jdbc.update("delete from user_roles where user_id = ?", stranger);
            jdbc.update("insert into user_roles (user_id, role_id) values (?, 'role_super_admin'), (?, ?)",
                    stranger, stranger, star);
            String current = admin("-du", "role_super_admin");
            assign(current, star, tenant, "expires_at", "null");

            at(THU, "09:00");
            assertThat(sent()).extracting(AdminSendRequest::userIds).containsExactly(List.of(current));
        } finally {
            jdbc.update("insert into role_permissions (role_id, permission_id) values ('role_super_admin', 'perm_all')");
        }
    }

    // ---- helpers

    /** A person of the school holding {@code role} and nothing else. */
    private String admin(String suffix, String role) {
        String id = tenant + suffix;
        user(id);
        jdbc.update("insert into user_roles (user_id, role_id) values (?, ?)", id, role);
        return id;
    }

    /** A role of its own that grants "*". */
    private void wildcardRole(String id) {
        jdbc.update("insert into roles (id, created_at, updated_at, name, description, is_default)"
                + " values (?, now(), now(), ?, 'x', false)", id, id);
        jdbc.update("insert into role_permissions (role_id, permission_id) values (?, 'perm_all')", id);
    }

    /** A scoped assignment of {@code role} to {@code userId} in {@code assignmentTenant}, with {@code column} set. */
    private void assign(String userId, String role, String assignmentTenant, String column, String value) {
        jdbc.update("insert into user_role_assignments (id, user_id, role_id, tenant_id, scope_type, assigned_by, created_at, "
                + column + ") values (?, ?, ?, ?, 'TENANT', 'usr_super_admin', now() - interval '2 days', " + value + ")",
                userId, userId, role, assignmentTenant);
    }

    private void employed(String userId, String column, LocalDate date) {
        jdbc.update("insert into employee_profiles (id, tenant_id, user_id, employee_code, " + column
                + ") values (?, ?, ?, ?, ?)", userId, tenant, userId, userId, java.sql.Date.valueOf(date));
    }

    private void user(String id) {
        teacher(tenant, id, root, "Quản trị");
        jdbc.update("delete from user_roles where user_id = ?", id);
    }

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
