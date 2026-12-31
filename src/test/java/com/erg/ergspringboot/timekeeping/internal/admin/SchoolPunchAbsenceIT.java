package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Holidays, leave and business trips: what is still asked for. */
class SchoolPunchAbsenceIT extends SchoolPunchITBase {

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
    void afternoonLeaveFreesOnlyTheAfternoon() {
        events.add(period(u, a, THU, "08:00", "08:45", 2, 1));
        assign(a, "4-AM-2", THU_SLOT);
        leave("PM");

        assertThat(today()).singleElement()
                .satisfies(s -> assertThat(s.periodEnd()).isEqualTo(instant(THU, "08:45")));
    }

    private void leave(String part) {
        String id = request(t, a, u, "LEAVE", "ANNUAL", THU, THU, "APPROVED");
        jdbc.update("update tk_requests set part = ? where id = ?", part, id);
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
}
