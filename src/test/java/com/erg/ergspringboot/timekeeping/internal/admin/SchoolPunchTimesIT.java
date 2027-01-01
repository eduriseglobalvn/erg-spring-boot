package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolInState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolOutState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchToday;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The three company times: their limits, audit, and what follows them. */
class SchoolPunchTimesIT extends SchoolPunchITBase {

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
        site(t, b, t + "-siteB", 100);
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
}
