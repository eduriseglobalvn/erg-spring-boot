package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.ReviewDecision;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ActionItem;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Bucket;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReviewCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayDashboard;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPersonStatus;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.LocalTime;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

class TodayDashboardServiceIT extends TodaySampleITBase {

    @Autowired PunchReviewService reviews;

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
    void anApprovedLateArrivalLeavesTheLateCountsButKeepsItsMinutes() {
        approvedLate(T, SCHOOL, u(0), TODAY);

        var today = dashboard.today(T, SCHOOL, TODAY);

        assertThat(today.late()).isEqualTo(5);
        assertThat(today.lateMinutesTotal()).isEqualTo(37);
        assertThat(today.bySite()).singleElement().satisfies(s -> assertThat(s.late()).isEqualTo(5));
        assertThat(person(today, u(0)).lateMinutes()).isEqualTo(10);
        assertThat(person(today, u(0)).lateApproved()).isTrue();
        assertThat(person(today, u(1)).lateApproved()).isFalse();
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
}
