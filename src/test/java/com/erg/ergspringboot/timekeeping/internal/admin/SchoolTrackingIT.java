package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolInState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolOutState;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import org.junit.jupiter.api.Test;

/** The admin's tracking of a day. */
class SchoolTrackingIT extends SchoolPunchITBase {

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
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isEqualTo(SchoolInState.ON_TIME);
            assertThat(r.outState()).isNull();
        });
    }

    @Test
    void someoneWhoNoLongerPunchesIsNotAskedForTheInTheyNeverMade() {
        assign();
        at(THU, "15:35");
        punch(OUT);
        jdbc.update("delete from user_roles where user_id = ?", u);
        entityManager.clear();
        at(THU, "23:00");
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.inState()).isNull();
            assertThat(r.outState()).isEqualTo(SchoolOutState.DONE);
        });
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
}
