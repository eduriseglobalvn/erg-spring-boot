package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolCandidate;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolSlot;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/** What the admin reads: candidates, slots, the list, and the routes. */
class SchoolAssignmentViewIT extends SchoolAssignmentITBase {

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

        siteConfigs.deleteSite(T, ADMIN, "site-" + T);
        flush();

        assertThat(jdbc.queryForObject("select active from tk_sites where id = ?", Boolean.class, "site-" + T))
                .isFalse();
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
