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
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.ReviewDecision;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ActionItem;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Bucket;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReminder;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReviewCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPeriodNote;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayDashboard;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPersonStatus;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

class TodayDashboardServiceIT extends AdminITBase {

    private static final String T = "tk-today-it";
    private static final String SCHOOL = "sch_today";
    private static final Instant SEVEN_LOCAL = Instant.parse("2026-11-12T00:00:00Z"); // 07:00 in Vietnam

    @Autowired TodayDashboardService dashboard;
    @Autowired PunchReviewService reviews;

    private String flagged;

    @BeforeEach
    void seed() {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'Cơ sở A', ?, 'school', 'active', now(), now())", SCHOOL, T, SCHOOL);
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values ('shift_today', ?, ?, 'Ca sáng', '07:30', '11:30', 1.0, '{1,2,3,4,5}',"
                + " '2020-01-01')", T, SCHOOL);
        for (int i = 0; i < 130; i++) teacher(T, u(i), SCHOOL, "Giáo viên " + i);
        for (int i = 0; i < 112; i++) { // IN at 07:mm with mm = i % 60
            String id = punch(T, SCHOOL, u(i), "IN", SEVEN_LOCAL.plusSeconds(60L * (i % 60)), i == 0 ? "FLAGGED" : "VALID");
            if (i == 0) flagged = id;
        }
        punch(T, SCHOOL, u(1), "OUT", SEVEN_LOCAL.plusSeconds(60L * 20), "VALID");
        punch(T, SCHOOL, u(120), "IN", SEVEN_LOCAL.plusSeconds(60L * 16), "REJECTED");
        int[] late = {10, 10, 8, 7, 6, 6}; // 47 minutes
        for (int i = 0; i < late.length; i++) day(T, SCHOOL, u(i), TODAY, "LATE_EARLY", "1.0", late[i], null);
        request(T, SCHOOL, u(129), "LEAVE", "ANNUAL", TODAY, TODAY, "APPROVED");
        when(calendar.teachersWithPeriodStarting(eq(T), anyCollection(), any(), any()))
                .thenReturn(Set.of(u(128), u(127), u(5)));
        when(notifications.send(any(), any(), any())).thenReturn(new AdminSendResponse("n1", 1, 0));
    }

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
        var result = dashboard.remind(T, "admin", List.of(u(128), u(129)));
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
    void aFailedCalendarReadLeavesNoLessonNote() {
        when(calendar.teachersWithPeriodStarting(eq(T), anyCollection(), any(), any()))
                .thenThrow(new IllegalStateException("calendar down"));

        var today = dashboard.today(T, SCHOOL, TODAY);

        assertThat(today.people()).hasSize(130).allMatch(p -> p.periodNote() == null);
        assertThat(person(today, u(126)).canRemind()).isTrue();
        assertThat(today.notPunchedWithPeriodSoon()).isZero();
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

    private static TodayPerson person(TodayDashboard today, String userId) {
        return today.people().stream().filter(p -> p.userId().equals(userId)).findFirst().orElseThrow();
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
    void countsTheSampleDay() {
        TodayDashboard today = dashboard.today(T, SCHOOL, TODAY);

        assertThat(today.total()).isEqualTo(130);
        assertThat(today.present()).isEqualTo(112);
        assertThat(today.late()).isEqualTo(6);
        assertThat(today.lateMinutesTotal()).isEqualTo(47);
        assertThat(today.leave()).isEqualTo(1);
        assertThat(today.notPunched()).isEqualTo(17); // 130 - 112 present - 1 on leave
        assertThat(today.notPunchedWithPeriodSoon()).isEqualTo(2);
        assertThat(today.inBuckets()).contains(new Bucket(LocalTime.of(7, 15), 30, 1));
        assertThat(today.actionItems()).extracting(ActionItem::kind)
                .containsExactlyInAnyOrder("NOT_PUNCHED_PERIOD_SOON", "NOT_PUNCHED_PERIOD_SOON", "PUNCH_REVIEW");
        assertThat(today.recentPunches()).hasSize(20);
        assertThat(today.bySite()).singleElement().satisfies(s -> {
            assertThat(s.total()).isEqualTo(130);
            assertThat(s.present()).isEqualTo(112);
        });
    }

    @Test
    void listsPeopleWithTheirDashboardStatusesAndCountedTimes() {
        secondSchool();
        request(T, SCHOOL, u(128), "BUSINESS", null, TODAY, TODAY, "APPROVED");
        punch(T, SCHOOL, "td_b0", "IN", SEVEN_LOCAL.plusSeconds(60), "VALID");
        var today = dashboard.today(T, SCHOOL, TODAY);
        assertThat(today.people()).filteredOn(p -> p.status() == TodayPersonStatus.PRESENT).hasSize(today.present());
        assertThat(today.people()).filteredOn(p -> p.status() == TodayPersonStatus.NOT_PUNCHED).hasSize(today.notPunched());
        assertThat(today.people()).filteredOn(p -> p.userId().equals(u(120))).singleElement()
                .satisfies(p -> assertThat(p.status().name()).isEqualTo("NOT_PUNCHED"));
        assertThat(today.people()).filteredOn(p -> p.userId().equals(u(129))).singleElement()
                .satisfies(p -> assertThat(p.status().name()).isEqualTo("LEAVE"));
        assertThat(today.people()).filteredOn(p -> p.userId().equals(u(128))).singleElement()
                .satisfies(p -> assertThat(p.status().name()).isEqualTo("BUSINESS"));
        assertThat(today.people()).filteredOn(p -> p.userId().equals("td_b0")).singleElement()
                .satisfies(p -> assertThat(p.schoolId()).isEqualTo(SCHOOL));
        var scoped = dashboard.today(T, new SchoolScope(Set.of("sch_today_b")), null, TODAY);
        assertThat(scoped.people()).noneMatch(p -> p.userId().equals(u(120)));
        var off = dashboard.today(T, SCHOOL, TODAY.plusDays(2));
        assertThat(off.people()).allMatch(p -> p.status() == TodayPersonStatus.OFF);
    }

    @Test
    void countedTimesAndStatusPrecedence() {
        punch(T, SCHOOL, u(1), "IN", SEVEN_LOCAL.minusSeconds(60), "REJECTED");
        punch(T, SCHOOL, u(1), "IN", SEVEN_LOCAL.plusSeconds(120), "VALID");
        punch(T, SCHOOL, u(1), "OUT", SEVEN_LOCAL.plusSeconds(1800), "VALID");
        punch(T, SCHOOL, u(1), "OUT", SEVEN_LOCAL.plusSeconds(2400), "REJECTED");
        request(T, SCHOOL, u(1), "BUSINESS", null, TODAY, TODAY, "APPROVED");
        request(T, SCHOOL, u(1), "LEAVE", "ANNUAL", TODAY, TODAY, "APPROVED");
        request(T, SCHOOL, u(128), "BUSINESS", null, TODAY, TODAY, "APPROVED");
        request(T, SCHOOL, u(128), "LEAVE", "ANNUAL", TODAY, TODAY, "APPROVED");
        var people = dashboard.today(T, SCHOOL, TODAY).people();
        assertThat(people).filteredOn(p -> p.userId().equals(u(1))).singleElement().satisfies(p -> {
            assertThat(p.status()).isEqualTo(TodayPersonStatus.PRESENT);
            assertThat(p.firstIn()).isEqualTo(SEVEN_LOCAL.plusSeconds(60));
            assertThat(p.lastOut()).isEqualTo(SEVEN_LOCAL.plusSeconds(1800));
            assertThat(p.lateMinutes()).isEqualTo(10);
        });
        assertThat(people).filteredOn(p -> p.userId().equals(u(120))).singleElement().satisfies(p -> {
            assertThat(p.firstIn()).isNull();
            assertThat(p.status()).isEqualTo(TodayPersonStatus.NOT_PUNCHED);
            assertThat(p.lateMinutes()).isZero();
        });
        assertThat(people).filteredOn(p -> p.userId().equals(u(128))).singleElement()
                .satisfies(p -> assertThat(p.status()).isEqualTo(TodayPersonStatus.BUSINESS));
    }

    @Test
    void ordersStatusGroupsThenFullNamesWithVietnameseCollation() {
        request(T, SCHOOL, u(128), "BUSINESS", null, TODAY, TODAY, "APPROVED");
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values ('td_off_school', ?, 'Off', 'td_off_school', 'school', 'active', now(), now())", T);
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values ('shift_td_off', ?, 'td_off_school', 'Ca sáng', '07:30', '11:30', 1.0, '{6}',"
                + " '2020-01-01')", T);
        teacher(T, "td_off", "td_off_school", "Đặng An");
        teacher(T, "td_off_2", "td_off_school", "Dương Bình");
        teacher(T, "td_off_3", "td_off_school", "Ánh Lê");
        teacher(T, "td_off_4", "td_off_school", "Anh Lê");
        teacher(T, "td_off_5", "td_off_school", "Bùi Chi");
        var people = dashboard.today(T, (String) null, TODAY).people();
        assertThat(people).extracting(TodayPerson::status).contains(TodayPersonStatus.values());
        assertThat(people).filteredOn(p -> p.userId().equals("td_off")).singleElement()
                .satisfies(p -> assertThat(p.status()).isEqualTo(TodayPersonStatus.OFF));
        assertThat(people).extracting(TodayPerson::status).isSorted();
        assertThat(people).filteredOn(p -> p.status() == TodayPersonStatus.OFF)
                .extracting(TodayPerson::name)
                .containsExactly("Anh Lê", "Ánh Lê", "Bùi Chi", "Dương Bình", "Đặng An");
    }

    @Test
    void rejectingAFlaggedPunchIsAuditedAndTheDayIsRebuilt() {
        var reviewed = reviews.review(T, "admin", flagged, new PunchReviewCommand(ReviewDecision.REJECT, "Không ở trường"));

        assertThat(reviewed.status()).isEqualTo(PunchStatus.REJECTED);
        flush();
        assertThat(jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ? and action = 'REVIEW_PUNCH'",
                Integer.class, T)).isEqualTo(1);
        assertThat(dashboard.today(T, SCHOOL, TODAY).present()).isEqualTo(111);
    }

    @Test
    void remindSkipsPeopleOfAnotherTenantUnknownIdsAndThoseWhoPunched() {
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values ('td_other', 'tk-today-other', 'td_other@example.test', 'Khác', 'active', now(), now())");

        var result = dashboard.remind(T, "admin", List.of(u(115), u(3), "td_other", "nobody"));

        assertThat(result.sent()).isEqualTo(1); // only u(115) has not punched in
        assertThat(result.skipped()).isEqualTo(3);
        verify(notifications).send(eq(T), eq("admin"), any());
    }

    private void secondSchool() {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, 'Cơ sở B', ?, 'school', 'active', now(), now())", "sch_today_b", T, "sch_today_b");
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values ('shift_today_b', ?, 'sch_today_b', 'Ca sáng', '07:30', '11:30', 1.0, '{1,2,3,4,5}',"
                + " '2020-01-01')", T);
        teacher(T, "td_b0", "sch_today_b", "Giáo viên B");
        punch(T, "sch_today_b", "td_b0", "IN", SEVEN_LOCAL, "VALID");
    }

    @Test
    void aSchoolScopedCallerIsRefusedAnotherSchool() {
        secondSchool();
        var mine = new SchoolScope(Set.of("sch_today_b"));

        assertThatThrownBy(() -> dashboard.today(T, mine, SCHOOL, TODAY)).isInstanceOfSatisfying(
                TimekeepingException.class,
                ex -> assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(dashboard.today(T, mine, "sch_today_b", TODAY).present()).isEqualTo(1);
    }

    @Test
    void withoutASchoolAScopedCallerGetsOnlyTheirSchoolsAndAWideOneGetsAll() {
        secondSchool();
        var mine = new SchoolScope(Set.of("sch_today_b"));

        assertThat(dashboard.today(T, mine, null, TODAY).bySite()).extracting(s -> s.schoolId())
                .containsExactly("sch_today_b");
        assertThat(dashboard.today(T, SchoolScope.TENANT, null, TODAY).bySite())
                .extracting(s -> s.schoolId()).containsExactlyInAnyOrder(SCHOOL, "sch_today_b");
        assertThat(dashboard.today(T, mine, null, TODAY).present()).isEqualTo(1);
    }

    @Test
    void remindSkipsPeopleOutsideTheCallersSchools() {
        secondSchool();
        var mine = new SchoolScope(Set.of("sch_today_b"));

        var result = dashboard.remind(T, mine, "scoped", List.of(u(115)), null);

        assertThat(result.sent()).isZero(); // u(115) works at the other school
    }

    private static String u(int i) {
        return "td_" + i;
    }
}
