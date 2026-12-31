package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolSlot;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Editing and stopping an assignment. */
class SchoolAssignmentChangeIT extends SchoolAssignmentITBase {

    @Test
    void changingTheSlotsOfAStartedAssignmentAppliesFromTomorrowAndKeepsTodaysPunch() {
        SchoolAssignment old = create(TODAY, TODAY.plusDays(30), THU);
        flush();
        String punch = UUID.randomUUID().toString();
        jdbc.update("insert into tk_school_punches (id, tenant_id, assignment_id, school_id, user_id, work_date,"
                + " direction, server_time, site_id, lat, lng, accuracy_m, distance_m, first_start, last_end,"
                + " idempotency_key) values (?, ?, ?, ?, ?, ?, 'IN', now(), ?, 10.7, 106.6, 10, 5, now(), now(), ?)",
                punch, T, old.id(), A, U, java.sql.Date.valueOf(TODAY), "site-" + T, punch);

        SchoolAssignment next = service.update(T, SchoolScope.TENANT, ADMIN, old.id(),
                command(TODAY, TODAY.plusDays(30), WED));
        flush();

        assertThat(next.id()).isNotEqualTo(old.id());
        assertThat(next.from()).isEqualTo(TODAY.plusDays(1));
        assertThat(next.status()).isEqualTo(SchoolAssignmentStatus.UPCOMING);
        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.ACTIVE)).singleElement()
                .satisfies(row -> {
                    assertThat(row.id()).isEqualTo(old.id());
                    assertThat(row.to()).isEqualTo(TODAY);
                    assertThat(row.slots()).extracting(SchoolSlot::slotId).containsExactly(THU);
                });
        assertThat(jdbc.queryForObject("select assignment_id from tk_school_punches where id = ?", String.class, punch))
                .isEqualTo(old.id());
    }

    @Test
    void anEndDateOnlyOrANotStartedAssignmentIsChangedInPlace() {
        SchoolAssignment started = create(TODAY, TODAY.plusDays(5), THU);
        assertThat(service.update(T, SchoolScope.TENANT, ADMIN, started.id(), command(TODAY, TODAY, THU)))
                .satisfies(row -> assertThat(row.id()).isEqualTo(started.id()))
                .satisfies(row -> assertThat(row.to()).isEqualTo(TODAY));

        SchoolAssignment later = create(TODAY.plusDays(7), TODAY.plusDays(20), THU);
        assertThat(service.update(T, SchoolScope.TENANT, ADMIN, later.id(),
                command(TODAY.plusDays(8), TODAY.plusDays(20), WED)).id()).isEqualTo(later.id());
        refused("INVALID_DATE_RANGE", () -> service.update(T, SchoolScope.TENANT, ADMIN, started.id(),
                command(TODAY.plusDays(1), TODAY.plusDays(2), THU)));
    }

    @Test
    void stoppingAlsoStopsTheFollowingRowAndLeavesRoomForANewOne() {
        SchoolAssignment old = create(TODAY, TODAY.plusDays(30), THU);
        SchoolAssignment next = service.update(T, SchoolScope.TENANT, ADMIN, old.id(),
                command(TODAY, TODAY.plusDays(30), WED));

        assertThat(service.stop(T, SchoolScope.TENANT, ADMIN, old.id()).status())
                .isEqualTo(SchoolAssignmentStatus.STOPPED);
        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.STOPPED))
                .extracting(SchoolAssignment::id).containsExactlyInAnyOrder(old.id(), next.id());
        refused("ASSIGNMENT_STOPPED", () -> service.stop(T, SchoolScope.TENANT, ADMIN, old.id()));
        refused("ASSIGNMENT_STOPPED", () -> service.update(T, SchoolScope.TENANT, ADMIN, old.id(),
                command(TODAY, TODAY, THU)));
        assertThat(create(TODAY, TODAY.plusDays(3), THU).status()).isEqualTo(SchoolAssignmentStatus.ACTIVE);
    }

    @Test
    void stoppingTheNewRowAlsoStopsTheOneStillRunningToday() {
        SchoolAssignment old = create(TODAY, TODAY.plusDays(30), THU);
        SchoolAssignment next = service.update(T, SchoolScope.TENANT, ADMIN, old.id(),
                command(TODAY, TODAY.plusDays(30), WED));

        service.stop(T, SchoolScope.TENANT, ADMIN, next.id());

        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.STOPPED))
                .extracting(SchoolAssignment::id).containsExactlyInAnyOrder(old.id(), next.id());
        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.ACTIVE)).isEmpty();
    }

    @Test
    void stoppingTheNewRowLeavesAnOlderOneWhoseEndWasMovedOn() {
        SchoolAssignment old = create(TODAY, TODAY.plusDays(30), THU);
        SchoolAssignment next = service.update(T, SchoolScope.TENANT, ADMIN, old.id(),
                command(TODAY, TODAY.plusDays(30), WED));
        service.update(T, SchoolScope.TENANT, ADMIN, next.id(), command(TODAY.plusDays(3), TODAY.plusDays(30), WED));
        service.update(T, SchoolScope.TENANT, ADMIN, old.id(), command(TODAY, TODAY.plusDays(2), THU));

        service.stop(T, SchoolScope.TENANT, ADMIN, next.id());

        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.ACTIVE))
                .extracting(SchoolAssignment::id).containsExactly(old.id());
    }

    @Test
    void stoppingLeavesASeparateLaterAssignmentAlone() {
        SchoolAssignment now = create(TODAY, TODAY.plusDays(10), THU);
        SchoolAssignment separate = create(TODAY.plusDays(40), TODAY.plusDays(50), THU);

        service.stop(T, SchoolScope.TENANT, ADMIN, now.id());

        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.UPCOMING))
                .extracting(SchoolAssignment::id).containsExactly(separate.id());
    }

    @Test
    void aNotStartedRowGivenToAnotherPersonDoesNotKeepTheFirstOnesSlots() {
        String other = "u2-" + T;
        teacher(T, other, A, "Người B");
        events.add(period(other, A, TODAY.plusDays(13), "08:00", "08:45", 2, 1));
        SchoolAssignment later = create(TODAY.plusDays(7), TODAY.plusDays(20), THU);

        refused("INVALID_SLOTS", () -> service.update(T, SchoolScope.TENANT, ADMIN, later.id(),
                new SchoolAssignmentCommand(other, A, List.of(THU), TODAY.plusDays(7), TODAY.plusDays(20))));
    }

    @Test
    void aRowMovedToStartTodayCountsFromTheEdit() {
        SchoolAssignment later = create(TODAY.plusDays(7), TODAY.plusDays(20), THU);
        flush();
        jdbc.update("update tk_school_assignments set created_at = '2026-01-01T00:00:00Z' where id = ?", later.id());
        entityManager.clear();

        service.update(T, SchoolScope.TENANT, ADMIN, later.id(), command(TODAY, TODAY.plusDays(20), THU));
        flush();

        assertThat(jdbc.queryForObject("select created_at > '2026-01-02' from tk_school_assignments where id = ?",
                Boolean.class, later.id())).isTrue();
    }

    @Test
    void aStartedAssignmentKeepsItsPersonSchoolAndFirstDay() {
        teacher(T, "u2-" + T, A, "Người B");
        String id = create(TODAY, TODAY, THU).id();

        refused("INVALID_USERS", () -> service.update(T, SchoolScope.TENANT, ADMIN, id,
                new SchoolAssignmentCommand("u2-" + T, A, List.of(THU), TODAY, TODAY)));
        // new slots apply from tomorrow, which is past the end
        refused("INVALID_DATE_RANGE", () -> service.update(T, SchoolScope.TENANT, ADMIN, id,
                command(TODAY, TODAY, WED)));
        create(TODAY.plusDays(5), TODAY.plusDays(9), WED);
        refused("ASSIGNMENT_OVERLAP", () -> service.update(T, SchoolScope.TENANT, ADMIN, id,
                command(TODAY, TODAY.plusDays(5), THU)));
    }

    @Test
    void listsByStatusAndKeepsAGoneSlotOnEdit() {
        SchoolAssignment ended = create(TODAY, TODAY, THU);
        SchoolAssignment later = create(TODAY.plusDays(7), TODAY.plusDays(20), THU, WED);
        flush();
        jdbc.update("update tk_school_assignments set starts_on = starts_on - 3, ends_on = ends_on - 3 where id = ?",
                ended.id());
        entityManager.clear();
        events.removeIf(e -> e.periodStart() == 2);

        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.ENDED))
                .extracting(SchoolAssignment::id).containsExactly(ended.id());
        assertThat(service.list(T, SchoolScope.TENANT, A, U, SchoolAssignmentStatus.UPCOMING))
                .extracting(SchoolAssignment::id).containsExactly(later.id());
        assertThat(service.update(T, SchoolScope.TENANT, ADMIN, later.id(),
                command(TODAY.plusDays(7), TODAY.plusDays(20), WED)).slots())
                .extracting(SchoolSlot::slotId, SchoolSlot::missing)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(WED, true));
    }
}
