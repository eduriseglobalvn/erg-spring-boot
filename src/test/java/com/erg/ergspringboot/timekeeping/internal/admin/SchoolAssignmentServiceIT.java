package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolCandidate;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolSlot;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** TODAY is Thursday 12/11/2026; u1 teaches at school A on Wednesdays and Thursdays. */
class SchoolAssignmentServiceIT extends AdminITBase {

    private static final String T = "tk-school-it";
    private static final String A = "sa-" + T;
    private static final String B = "sb-" + T;
    private static final String U = "u1-" + T;
    private static final String ADMIN = "admin-" + T;
    private static final String THU = "4-PM-6";
    private static final String WED = "3-AM-2";

    @Autowired SchoolAssignmentService service;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired SiteShiftConfigService sitesShifts;
    @MockitoBean TeachingPeriodReadPort timetable;

    /** Mutable: a test drops a slot from the published timetable. */
    private final List<TeachingPeriod> events = new ArrayList<>();

    @BeforeEach
    void seed() {
        for (String school : List.of(A, B)) {
            jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                    + " values (?, ?, ?, ?, 'school', 'active', now(), now())", school, T, school, school);
        }
        site(A, "site-" + T);
        teacher(T, U, A, "Người A");
        events.clear();
        for (LocalDate week = TODAY; week.isBefore(TODAY.plusDays(60)); week = week.plusWeeks(1)) {
            events.add(period(U, A, week, "14:00", "15:30", 6, 2));
            events.add(period(U, A, week.plusWeeks(1).with(DayOfWeek.WEDNESDAY), "08:00", "08:45", 2, 1));
        }
        when(timetable.periods(anyString(), any(), any(), anyString(), any(), any())).thenAnswer(call -> {
            LocalDate from = call.getArgument(1);
            LocalDate to = call.getArgument(2);
            String school = call.getArgument(4);
            String teacher = call.getArgument(5);
            return events.stream().filter(e -> {
                LocalDate day = e.start().atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate();
                return !day.isBefore(from) && !day.isAfter(to) && e.schoolId().equals(school)
                        && (teacher == null || e.teacherUserId().equals(teacher));
            }).toList();
        });
    }

    private void site(String school, String id) {
        jdbc.update("insert into tk_sites (id, tenant_id, school_id, name, lat, lng) values (?, ?, ?, ?, 10.7, 106.6)",
                id, T, school, id);
    }

    private static TeachingPeriod period(String user, String school, LocalDate date, String from, String to, int no,
            int count) {
        return new TeachingPeriod(UUID.randomUUID().toString(), user, "Người A", "MAIN", "c1", "6A1", "s1", "Tin học",
                school, school, "l1", "Khối 6", instant(date, from), instant(date, to), no, count, "grade-6", List.of());
    }

    private static SchoolAssignmentCommand command(LocalDate from, LocalDate to, String... slotIds) {
        return new SchoolAssignmentCommand(U, A, List.of(slotIds), from, to);
    }

    private SchoolAssignment create(LocalDate from, LocalDate to, String... slotIds) {
        return service.create(T, SchoolScope.TENANT, ADMIN, command(from, to, slotIds));
    }

    private void refused(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(TimekeepingException.class,
                e -> assertThat(e.getCode()).isEqualTo(code));
    }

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
        site(B, "site-b-" + T);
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
    void theListReadsOnlyTheFourWeeksEachRowNeeds() {
        create(TODAY, TODAY.plusDays(10), THU);
        create(TODAY.plusDays(45), TODAY.plusDays(50), THU);
        org.mockito.Mockito.clearInvocations(timetable);

        service.list(T, SchoolScope.TENANT, A, null, null);

        var from = org.mockito.ArgumentCaptor.forClass(LocalDate.class);
        var to = org.mockito.ArgumentCaptor.forClass(LocalDate.class);
        org.mockito.Mockito.verify(timetable, org.mockito.Mockito.atLeastOnce())
                .periods(anyString(), from.capture(), to.capture(), anyString(), any(), any());
        assertThat(from.getAllValues()).containsExactly(TODAY, TODAY.plusDays(45));
        assertThat(to.getAllValues()).containsExactly(TODAY.plusDays(27), TODAY.plusDays(72));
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
    void aOneSchoolAdminCannotTouchAnotherSchoolsAssignment() {
        String id = create(TODAY, TODAY.plusDays(3), THU).id();
        SchoolScope onlyB = new SchoolScope(Set.of(B));

        refused("SCHOOL_SCOPE_FORBIDDEN", () -> service.stop(T, onlyB, ADMIN, id));
        refused("NOT_FOUND", () -> service.stop("other", SchoolScope.TENANT, ADMIN, id));
        assertThat(service.list(T, onlyB, null, null, null)).isEmpty();
        refused("SCHOOL_SCOPE_FORBIDDEN", () -> service.candidates(T, onlyB, A));
    }

    @Test
    void offersThoseWhoTeachThereAndTheirWeeklySlots() {
        teacher(T, "u2-" + T, A, "Người B");

        assertThat(service.candidates(T, SchoolScope.TENANT, A)).containsExactly(new SchoolCandidate(U, "Người A"));
        var options = service.periodOptions(T, SchoolScope.TENANT, U, A, null);
        assertThat(options.hasSite()).isTrue();
        assertThat(options.slots()).extracting(SchoolSlot::slotId).containsExactly(WED, THU);
        assertThat(service.periodOptions(T, SchoolScope.TENANT, "u2-" + T, A, null).slots()).isEmpty();
    }

    @Test
    void aSlotGoneFromTheTimetableIsMarkedMissing() {
        create(TODAY, TODAY.plusDays(30), THU, WED);
        events.removeIf(e -> e.periodStart() == 2);

        assertThat(service.list(T, SchoolScope.TENANT, A, U, null).getFirst().slots())
                .extracting(SchoolSlot::slotId, SchoolSlot::missing)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(WED, true),
                        org.assertj.core.groups.Tuple.tuple(THU, false));
    }

    @Test
    void aSiteWithASchoolPunchIsSwitchedOffNotDeleted() {
        SchoolAssignment a = create(TODAY, TODAY, THU);
        flush();
        jdbc.update("insert into tk_school_punches (id, tenant_id, assignment_id, school_id, user_id, work_date,"
                + " direction, server_time, site_id, lat, lng, accuracy_m, distance_m, first_start, last_end,"
                + " idempotency_key) values ('p1', ?, ?, ?, ?, ?, 'IN', now(), ?, 10.7, 106.6, 10, 5, now(), now(), 'k')",
                T, a.id(), A, U, java.sql.Date.valueOf(TODAY), "site-" + T);

        sitesShifts.deleteSite(T, ADMIN, "site-" + T);
        flush();

        assertThat(jdbc.queryForObject("select active from tk_sites where id = ?", Boolean.class, "site-" + T))
                .isFalse();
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

    @Test
    void anUnreadableTimetableIsReportedNotTreatedAsEmpty() {
        // doThrow: when(...) would run the seeded answer with null arguments
        org.mockito.Mockito.doThrow(new IllegalStateException("down")).when(timetable)
                .periods(anyString(), any(), any(), anyString(), any(), any());

        refused("SCHEDULE_UNAVAILABLE", () -> create(TODAY, TODAY, THU));
    }

    @Test
    void theRoutesNeedManageToWriteAndKeepTheAdminsScope() throws Exception {
        String body = "{\"userId\":\"" + U + "\",\"schoolId\":\"" + A + "\",\"slotIds\":[\"" + THU
                + "\"],\"from\":\"" + TODAY + "\",\"to\":\"" + TODAY + "\"}";
        String path = "/api/v1/timekeeping/admin/school-assignments";

        mvc.perform(as(post(path), "timekeeping.read", "*").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        // manage, but of another school
        mvc.perform(as(post(path), "timekeeping.manage", B).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errors").value("SCHOOL_SCOPE_FORBIDDEN"));
        mvc.perform(as(post(path), "timekeeping.manage", A).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slots[0].slotId").value(THU));
    }

    private static <B2 extends AbstractMockHttpServletRequestBuilder<B2>> B2 as(B2 request, String permission,
            String schools) {
        return request.header("X-Tenant-ID", T).header("X-User-ID", ADMIN).header("X-Managed-EducationUnit-IDs", schools)
                .header("X-Roles", "lms.instructor").header("X-Permissions", permission);
    }
}
