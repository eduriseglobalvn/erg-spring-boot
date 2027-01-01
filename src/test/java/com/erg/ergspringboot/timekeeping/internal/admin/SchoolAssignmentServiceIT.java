package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolSlot;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Creating an assignment and what is refused. */
class SchoolAssignmentServiceIT extends SchoolAssignmentITBase {

    @Test
    void createsAnAssignmentFromThePickedSlotsAndAuditsIt() {
        SchoolAssignment created = create(TODAY, TODAY.plusDays(30), THU, WED);
        flush();

        assertThat(created.status()).isEqualTo(SchoolAssignmentStatus.ACTIVE);
        assertThat(created.userName()).isEqualTo("Người A");
        assertThat(created.slots()).extracting(SchoolSlot::slotId).containsExactly(WED, THU);
        assertThat(created.slots()).noneMatch(SchoolSlot::missing);
        assertThat(service.list(T, SchoolScope.TENANT, A, null, null)).containsExactly(created);
        assertThat(jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ?"
                + " and action = 'CREATE_SCHOOL_ASSIGNMENT' and target_id = ?", Integer.class, T, created.id()))
                .isEqualTo(1);
    }

    @Test
    void refusesWhatTheAdminMayNotAssign() {
        SchoolScope onlyB = new SchoolScope(Set.of(B));
        refused("SCHOOL_SCOPE_FORBIDDEN", () -> service.create(T, onlyB, ADMIN, command(TODAY, TODAY, THU)));
        refused("NOT_FOUND", () -> service.create("other", SchoolScope.TENANT, ADMIN, command(TODAY, TODAY, THU)));
        refused("SCHOOL_HAS_NO_SITE", () -> service.create(T, SchoolScope.TENANT, ADMIN,
                new SchoolAssignmentCommand(U, B, List.of(THU), TODAY, TODAY)));
        site(T, B, "site-b-" + T, 100);
        forgetCachedSchoolSetup();
        refused("NO_PERIODS_AT_SCHOOL", () -> service.create(T, SchoolScope.TENANT, ADMIN,
                new SchoolAssignmentCommand(U, B, List.of(THU), TODAY, TODAY)));
        refused("USER_CANNOT_PUNCH", () -> service.create(T, SchoolScope.TENANT, ADMIN,
                new SchoolAssignmentCommand("nobody", A, List.of(THU), TODAY, TODAY)));
        refused("INVALID_SLOTS", () -> create(TODAY, TODAY, "2-AM-1"));
        refused("INVALID_SLOTS", () -> create(TODAY, TODAY));
        refused("INVALID_DATE_RANGE", () -> create(TODAY.minusDays(1), TODAY, THU));
        refused("INVALID_DATE_RANGE", () -> create(TODAY.plusDays(1), TODAY, THU));
        refused("INVALID_DATE_RANGE", () -> create(TODAY, TODAY.plusDays(367), THU));
    }

    @Test
    void oneAssignmentPerPersonSchoolAndDay() {
        create(TODAY, TODAY.plusDays(10), THU);

        refused("ASSIGNMENT_OVERLAP", () -> create(TODAY.plusDays(10), TODAY.plusDays(20), WED));
        assertThat(create(TODAY.plusDays(11), TODAY.plusDays(20), WED).status())
                .isEqualTo(SchoolAssignmentStatus.UPCOMING);
    }

    @Test
    void aNullOrBlankSlotIdIsRefusedNotAServerError() {
        String started = create(TODAY, TODAY.plusDays(10), THU).id();
        String later = create(TODAY.plusDays(20), TODAY.plusDays(30), THU).id();
        for (List<String> slots : List.of(java.util.Arrays.asList((String) null), List.of(" "))) {
            var command = new SchoolAssignmentCommand(U, A, slots, TODAY, TODAY.plusDays(10));
            refused("INVALID_SLOTS", () -> service.create(T, SchoolScope.TENANT, ADMIN, command));
            refused("INVALID_SLOTS", () -> service.update(T, SchoolScope.TENANT, ADMIN, started, command));
            refused("INVALID_SLOTS", () -> service.update(T, SchoolScope.TENANT, ADMIN, later, command));
        }
    }

    @Test
    void anUnreadableTimetableIsReportedNotTreatedAsEmpty() {
        // doThrow: when(...) would run the seeded answer with null arguments
        org.mockito.Mockito.doThrow(new IllegalStateException("down")).when(timetable)
                .periods(anyString(), any(), any(), anyString(), any(), any());

        refused("SCHEDULE_UNAVAILABLE", () -> create(TODAY, TODAY, THU));
    }
}
