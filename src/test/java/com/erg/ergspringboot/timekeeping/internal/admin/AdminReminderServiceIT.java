package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.common.response.notifications.NotificationResponses.AdminSendResponse;
import com.erg.ergspringboot.notifications.NotificationPushOptions;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReminder;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPeriodNote;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

/** The admin's "Nhắc chấm công" and its history on the today board. */
class AdminReminderServiceIT extends TodaySampleITBase {

    @Test
    void everyPressSendsAndIsRecorded() {
        assertThat(press("k1", u(115)).sent()).isEqualTo(1);
        assertThat(press("k2", u(115)).sent()).isEqualTo(1);

        var sends = ArgumentCaptor.forClass(AdminSendRequest.class);
        verify(notifications, times(2)).send(eq(T), eq("admin"), sends.capture());
        assertThat(sends.getAllValues()).extracting(AdminSendRequest::idempotencyKey).doesNotHaveDuplicates();
        assertThat(recorded()).isEqualTo(2);
    }

    @Test
    void theSamePressIsSentOnce() {
        assertThat(press("k1", u(115)).sent()).isEqualTo(1);
        assertThat(press("k1", u(115)).sent()).isEqualTo(1);

        verify(notifications, times(1)).send(eq(T), eq("admin"), any());
        assertThat(recorded()).isEqualTo(1);
    }

    @Test
    void aRetryAnswersSentEvenIfThePersonPunchedInSince() {
        press("k1", u(115));
        punch(T, SCHOOL, u(115), "IN", NOW.plusSeconds(60), "VALID");

        assertThat(press("k1", u(115)).sent()).isEqualTo(1);
        verify(notifications, times(1)).send(eq(T), eq("admin"), any());
    }

    @Test
    void withoutAKeyEveryRequestIsItsOwnPress() {
        press(null, u(115));
        press(null, u(115));

        verify(notifications, times(2)).send(eq(T), eq("admin"), any());
    }

    @Test
    void aReminderNobodyReceivesIsNotCounted() {
        when(notifications.send(any(), any(), any())).thenReturn(new AdminSendResponse("n1", 0, 0));

        var result = press("k1", u(115));

        assertThat(result.sent()).isZero();
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(recorded()).isZero();
    }

    @Test
    void theReminderIsPushedLikeTheAutomaticOne() {
        press("k1", u(115)); // 08:00: two hours later is before IN closes at 11:30
        flush();
        jdbc.update("update tk_shifts set end_time = '09:00' where id = 'shift_today'");
        cacheManager.getCache("timekeepingSchoolSetup").clear();
        entityManager.clear(); // the shift is already loaded in this test's transaction
        press("k2", u(115)); // IN closes at 09:00, sooner than two hours

        var sends = ArgumentCaptor.forClass(AdminSendRequest.class);
        verify(notifications, times(2)).send(eq(T), eq("admin"), sends.capture());
        assertThat(sends.getAllValues()).extracting(AdminSendRequest::data).containsExactly(
                pushData("2026-11-12T03:00:00Z"), pushData("2026-11-12T02:00:00Z"));
    }

    private static Map<String, String> pushData(String expiresAt) {
        return Map.of(NotificationPushOptions.URGENCY, NotificationPushOptions.URGENCY_HIGH,
                NotificationPushOptions.OPEN, NotificationPushOptions.OPEN_ACTION,
                NotificationPushOptions.EXPIRES_AT, expiresAt);
    }

    @Test
    void aKeyThatIsTooLongIsRefused() {
        assertThatThrownBy(() -> press("k".repeat(65), u(115))).isInstanceOfSatisfying(TimekeepingException.class,
                ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("INVALID_IDEMPOTENCY_KEY");
                });
        verifyNoInteractions(notifications);
    }

    @Test
    void everyoneWithoutAnInCanBeRemindedWithTheirLessonNote() {
        lessons();

        var today = dashboard.today(T, SCHOOL, TODAY);

        assertThat(person(today, u(128)).periodNote()).isEqualTo(TodayPeriodNote.SOON);
        assertThat(person(today, u(127)).periodNote()).isEqualTo(TodayPeriodNote.TODAY);
        assertThat(person(today, u(126)).periodNote()).isEqualTo(TodayPeriodNote.NONE);
        assertThat(List.of(u(128), u(127), u(126))).allMatch(id -> person(today, id).canRemind());
        assertThat(person(today, u(3)).canRemind()).isFalse(); // punched in
        assertThat(person(today, u(3)).periodNote()).isNull();
        assertThat(press("k1", u(126)).sent()).isEqualTo(1);
        assertThat(dashboard.today(T, SCHOOL, TODAY.minusDays(1)).people())
                .allMatch(p -> !p.canRemind() && p.periodNote() == null);
    }

    @Test
    void peopleWhoNeedNotPunchCannotBeReminded() {
        request(T, SCHOOL, u(128), "BUSINESS", null, TODAY, TODAY, "APPROVED");

        var today = dashboard.today(T, SCHOOL, TODAY);

        assertThat(person(today, u(128)).canRemind()).isFalse();
        assertThat(person(today, u(129)).canRemind()).isFalse(); // on leave
        var result = dashboard.remind(T, SchoolScope.TENANT, "admin", List.of(u(128), u(129)), null);
        assertThat(result.sent()).isZero();
        verifyNoInteractions(notifications);
    }

    @Test
    void aPersonWorkingFromHomeCanBeReminded() {
        request(T, SCHOOL, u(115), "WFH", null, TODAY, TODAY, "APPROVED");

        assertThat(person(dashboard.today(T, SCHOOL, TODAY), u(115)).canRemind()).isTrue();
        assertThat(press("k1", u(115)).sent()).isEqualTo(1);
    }

    @Test
    void aDayOffHasNobodyToRemind() {
        jdbc.update("insert into tk_holidays (id, tenant_id, holiday_date, name) values ('hol_today', ?, ?, 'Nghỉ lễ')",
                T, java.sql.Date.valueOf(TODAY));

        nobodyCanBeReminded();
    }

    @Test
    void nobodyIsRemindedOnceInIsClosed() {
        jdbc.update("update tk_shifts set end_time = '07:45' where id = 'shift_today'"); // IN closes before 08:00

        nobodyCanBeReminded();
    }

    @Test
    void aLockedPeriodHasNobodyToRemind() {
        jdbc.update("insert into tk_period_locks (id, tenant_id, school_id, period, locked_at, locked_by)"
                + " values ('lock_today', ?, ?, '2026-11', now(), 'admin')", T, SCHOOL);

        nobodyCanBeReminded();
    }

    @Test
    void listsTodaysRemindersNewestFirst() {
        admin("td_admin_a", "Admin A");
        admin("td_admin_b", "Admin B");
        dashboard.remind(T, SchoolScope.TENANT, "td_admin_a", List.of(u(115)), "k1");
        flush();
        jdbc.update("update tk_audit_log set at = ? where tenant_id = ?", java.sql.Timestamp.from(NOW.minusSeconds(60)), T);
        entityManager.clear();
        dashboard.remind(T, SchoolScope.TENANT, "td_admin_b", List.of(u(115)), "k2");

        assertThat(dashboard.today(T, SCHOOL, TODAY).reminders()).containsExactly(
                new PunchReminder(u(115), "Giáo viên 115", NOW, "Admin B", null),
                new PunchReminder(u(115), "Giáo viên 115", NOW.minusSeconds(60), "Admin A", null));
    }

    @Test
    void aRemindedPersonWhoPunchedInStaysListed() {
        press("k1", u(115));
        punch(T, SCHOOL, u(115), "IN", NOW.plusSeconds(120), "VALID");

        assertThat(dashboard.today(T, SCHOOL, TODAY).reminders()).singleElement()
                .satisfies(r -> assertThat(r.punchedInAt()).isEqualTo(NOW.plusSeconds(120)));
    }

    @Test
    void remindersFollowTheViewersSchoolsAndDay() {
        secondSchool();
        jdbc.update("insert into tk_audit_log (id, tenant_id, actor_id, action, target_type, target_id, detail, at)"
                + " values ('log_yesterday', ?, 'admin', 'REMIND_PUNCH', 'PUNCH_REMINDER', ?, '{}', ?)", T, u(116),
                java.sql.Timestamp.from(instant(TODAY.minusDays(1), "23:59")));
        press("k1", u(115));

        assertThat(dashboard.today(T, SCHOOL, TODAY).reminders()).extracting(PunchReminder::userId)
                .containsExactly(u(115));
        assertThat(dashboard.today(T, new SchoolScope(Set.of("sch_today_b")), null, TODAY).reminders()).isEmpty();
    }

    @Test
    void automaticRemindersAreNotListed() {
        assertThat(dashboard.today(T, SCHOOL, TODAY).reminders()).isEmpty();
    }

    private void admin(String id, String name) {
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values (?, ?, ?, ?, 'active', now(), now())", id, T, id + "@example.test", name);
    }

    /** u(128) starts within 30 minutes, u(127) later today. */
    private void lessons() {
        when(calendar.teachersWithPeriodStarting(eq(T), anyCollection(), any(), any())).thenAnswer(call ->
                Duration.between(call.getArgument(2), call.<Instant>getArgument(3)).toMinutes() == 30
                        ? Set.of(u(128)) : Set.of(u(128), u(127)));
    }

    private void nobodyCanBeReminded() {
        assertThat(dashboard.today(T, SCHOOL, TODAY).people()).noneMatch(TodayPerson::canRemind);
        assertThat(press("k1", u(115)).sent()).isZero();
        verifyNoInteractions(notifications);
    }

    private RemindResult press(String key, String userId) {
        return dashboard.remind(T, SchoolScope.TENANT, "admin", List.of(userId), key);
    }

    private int recorded() {
        flush();
        return jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ? and action = 'REMIND_PUNCH'",
                Integer.class, T);
    }

    @Test
    void remindSkipsPeopleOfAnotherTenantUnknownIdsAndThoseWhoPunched() {
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values ('td_other', 'tk-today-other', 'td_other@example.test', 'Khác', 'active', now(), now())");

        var result = dashboard.remind(T, SchoolScope.TENANT, "admin", List.of(u(115), u(3), "td_other", "nobody"), null);

        assertThat(result.sent()).isEqualTo(1); // only u(115) has not punched in
        assertThat(result.skipped()).isEqualTo(3);
        verify(notifications).send(eq(T), eq("admin"), any());
    }

    @Test
    void remindSkipsPeopleOutsideTheCallersSchools() {
        secondSchool();
        teacher(T, "td_b1", "sch_today_b", "Giáo viên B1");
        var mine = new SchoolScope(Set.of("sch_today_b"));

        var result = dashboard.remind(T, mine, "scoped", List.of(u(115), "td_b1"), null);

        assertThat(result.sent()).isEqualTo(1); // td_b1 is theirs, u(115) works at the other school
        assertThat(result.skipped()).isEqualTo(1);
    }

    @Test
    void someoneWhoDoesNotPunchIsNeverReminded() {
        admin("td_student", "Học sinh"); // active, in the school, without timekeeping.self
        jdbc.update("insert into user_access_scopes (id, user_id, education_unit_id, role, created_at, updated_at)"
                + " values ('scope_td_student', 'td_student', ?, 'lms.learner', now(), now())", SCHOOL);

        var result = press("k1", "td_student");

        assertThat(result.sent()).isZero();
        verifyNoInteractions(notifications);
        assertThat(recorded()).isZero();
    }
}
