package com.erg.ergspringboot.timekeeping.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.common.response.notifications.NotificationResponses.AdminSendResponse;
import com.erg.ergspringboot.timekeeping.internal.admin.AdminITBase;
import com.erg.ergspringboot.timekeeping.internal.request.RequestServiceIT.Fixture;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/** Auth and scoping basics of /api/v1/timekeeping/admin and /approvals. */
class TimekeepingAdminControllerIT extends AdminITBase {

    private static final String T = "tk-admin-web";
    private static final String ADMIN = "/api/v1/timekeeping/admin";
    private static final String APPROVALS = "/api/v1/timekeeping/approvals";

    @Autowired MockMvc mvc;

    private Fixture f;

    @BeforeEach
    void seed() {
        f = Fixture.seed(jdbc, T, "aw");
    }

    @Test
    void aTeacherCannotUseTheAdminOrApprovalApi() throws Exception {
        mvc.perform(as(get(ADMIN + "/today"), f.teacher(), "timekeeping.self")).andExpect(status().isForbidden());
        mvc.perform(as(get(APPROVALS), f.teacher(), "timekeeping.self")).andExpect(status().isForbidden());
        // an approver without manage cannot open the ALL tab or the admin API
        mvc.perform(as(get(APPROVALS).param("box", "ALL"), f.lead(), "timekeeping.approve"))
                .andExpect(status().isForbidden());
        mvc.perform(as(get(ADMIN + "/sites"), f.lead(), "timekeeping.approve")).andExpect(status().isForbidden());
    }

    @Test
    void theIdempotencyKeyHeaderNamesThePress() throws Exception {
        when(notifications.send(any(), any(), any())).thenReturn(new AdminSendResponse("n1", 1, 0));

        mvc.perform(as(post(ADMIN + "/remind").header("Idempotency-Key", "press-7")
                .contentType(MediaType.APPLICATION_JSON).content("{\"userIds\":[\"%s\"]}".formatted(f.vp())),
                "admin", "timekeeping.manage"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.sent").value(1));

        var sent = ArgumentCaptor.forClass(AdminSendRequest.class);
        verify(notifications).send(eq(T), eq("admin"), sent.capture());
        assertThat(sent.getValue().idempotencyKey()).endsWith(":press-7");
    }

    @Test
    void anAdminSeesTodayButNotAnotherTenantsSchool() throws Exception {
        mvc.perform(as(get(ADMIN + "/today").param("schoolId", f.school()), "admin", "timekeeping.manage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.date").value("2026-11-12"));
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values ('sch_other_tenant', 'tk-other', 'Khác', 'sch_other_tenant', 'school', 'active', now(), now())");
        mvc.perform(as(get(ADMIN + "/today").param("schoolId", "sch_other_tenant"), "admin", "timekeeping.manage"))
                .andExpect(status().isNotFound());
        mvc.perform(as(get(ADMIN + "/timesheet").param("schoolId", f.school()).param("period", "11-2026"), "admin",
                "timekeeping.manage")).andExpect(status().isBadRequest());
    }

    @Test
    void siteCrudValidatesAndDeletesWith204() throws Exception {
        String site = """
                {"schoolId":"%s","name":"Cổng chính","lat":21.0285,"lng":105.8542,"radiusM":%d}""";
        mvc.perform(as(post(ADMIN + "/sites").contentType(MediaType.APPLICATION_JSON)
                .content(site.formatted(f.school(), 40)), "admin", "timekeeping.manage"))
                .andExpect(status().isBadRequest());
        String body = mvc.perform(as(post(ADMIN + "/sites").contentType(MediaType.APPLICATION_JSON)
                .content(site.formatted(f.school(), 150)), "admin", "timekeeping.manage"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.data.id");

        mvc.perform(as(delete(ADMIN + "/sites/" + id), "admin", "timekeeping.manage")).andExpect(status().isNoContent());
        mvc.perform(as(delete(ADMIN + "/sites/" + id), "admin", "timekeeping.manage")).andExpect(status().isNotFound());
    }

    @Test
    void cancellingTaughtPeriodsAnswers409WithTheImpactInData() throws Exception {
        jdbc.update("insert into academic_classes (id, tenant_id, school_id, name, created_at, updated_at)"
                + " values ('cls_aw', ?, ?, '6A1', now(), now())", T, f.school());
        jdbc.update("insert into curriculum_subjects (id, tenant_id, code, name, created_at, updated_at) values ('sub_aw', ?, 'sub_aw', 'Tin', now(), now())", T);
        jdbc.update("insert into teaching_schedule_batches (id, tenant_id, school_id, apply_from, repeat_weeks, status, label)"
                + " values ('batch_aw', ?, ?, date '2026-11-02', 10, 'PUBLISHED', 'Đợt 1')", T, f.school());
        java.time.OffsetDateTime start = LocalDate.of(2026, 11, 10).atTime(7, 0)
                .atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toOffsetDateTime();
        jdbc.update("insert into teaching_schedule_events (id, tenant_id, batch_id, school_id, academic_class_id, subject_id,"
                + " start_at, end_at, weekday, period_start, period_count, status, note) values ('ev_aw', ?, 'batch_aw', ?,"
                + " 'cls_aw', 'sub_aw', ?, ?, 2, 1, 1, 'PUBLISHED', 'REPORTED')", T, f.school(),
                java.sql.Timestamp.from(start.toInstant()), java.sql.Timestamp.from(start.plusMinutes(45).toInstant()));
        mvc.perform(as(post(ADMIN + "/holidays").contentType(MediaType.APPLICATION_JSON)
                .content("{\"from\":\"2026-11-10\",\"name\":\"Nghỉ\",\"kind\":\"COMPANY\",\"payMode\":\"PAID\","
                        + "\"teachingAction\":\"CANCEL\"}"), "admin", "timekeeping.manage"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("HOLIDAY_AFFECTS_PAST_PERIODS"))
                .andExpect(jsonPath("$.data.taughtPeriods").value(1))
                .andExpect(jsonPath("$.data.reportedPeriods").value(1))
                .andExpect(jsonPath("$.data.dates[0]").value("2026-11-10"));
    }

    @Test
    void anApproverWhoIsNotOnTheRequestGets404AndRejectNeedsAComment() throws Exception {
        String id = request(T, f.school(), f.teacher(), "LEAVE", "SICK", LocalDate.of(2026, 11, 16),
                LocalDate.of(2026, 11, 16), "PENDING");
        jdbc.update("insert into tk_request_steps (id, tenant_id, request_id, step_no, resolver, approver_id)"
                + " values ('st-aw-1', ?, ?, 1, 'MANAGER', ?)", T, id, f.lead());

        mvc.perform(as(get(APPROVALS + "/" + id), f.vp(), "timekeeping.approve")).andExpect(status().isNotFound());
        mvc.perform(as(post(APPROVALS + "/" + id + "/approve"), f.vp(), "timekeeping.approve"))
                .andExpect(status().isNotFound());
        mvc.perform(as(get(APPROVALS + "/" + id), f.lead(), "timekeeping.approve")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canAct").value(true))
                .andExpect(jsonPath("$.data.actingOnBehalf").value(false));
        mvc.perform(as(post(APPROVALS + "/" + id + "/reject").contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\" \"}"), f.lead(), "timekeeping.approve")).andExpect(status().isBadRequest());
    }

    @Test
    void aCallerScopedToAnotherSchoolIsRefusedThisSchoolAndSeesOnlyTheirOwnWhenNoneIsAsked() throws Exception {
        mvc.perform(asScoped(get(ADMIN + "/timesheet").param("schoolId", f.school()).param("period", "2026-11"),
                "timekeeping.read", "sch_somewhere_else")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errors").value("SCHOOL_SCOPE_FORBIDDEN"));
        mvc.perform(asScoped(get(ADMIN + "/today").param("schoolId", f.school()), "timekeeping.read", "sch_somewhere_else"))
                .andExpect(status().isForbidden());
        mvc.perform(asScoped(get(ADMIN + "/today"), "timekeeping.read", "sch_somewhere_else"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.bySite").isEmpty());
        mvc.perform(asScoped(get(ADMIN + "/today").param("schoolId", f.school()), "timekeeping.read", f.school()))
                .andExpect(status().isOk());
        mvc.perform(asScoped(get("/api/v1/timekeeping/admin/teaching/periods").param("schoolId", f.school()),
                "timekeeping.approve", "sch_somewhere_else")).andExpect(status().isForbidden());
    }

    @Test
    void theMergedTimesheetIsReadOnlyScopedAndNeedsTheSameRightAsTheSchoolSheet() throws Exception {
        day(T, f.school(), f.teacher(), LocalDate.of(2026, 11, 2), "FULL", "1.0", 0, null);
        mvc.perform(as(get(ADMIN + "/timesheet/all").param("period", "2026-11"), f.teacher(), "timekeeping.self"))
                .andExpect(status().isForbidden());
        mvc.perform(as(get(ADMIN + "/timesheet/all").param("period", "2026-11"), "admin", "timekeeping.read"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.period").value("2026-11"))
                .andExpect(jsonPath("$.data.schools[?(@.schoolId == '" + f.school() + "')].stage").value("COLLECT"))
                .andExpect(jsonPath("$.data.rows[?(@.userId == '" + f.teacher() + "')].work").value(1.0));
        mvc.perform(asScoped(get(ADMIN + "/timesheet/all").param("period", "2026-11"), "timekeeping.read",
                "sch_somewhere_else")).andExpect(status().isOk()).andExpect(jsonPath("$.data.schools").isEmpty())
                .andExpect(jsonPath("$.data.rows").isEmpty());
        mvc.perform(as(get(ADMIN + "/timesheet/all").param("period", "11-2026"), "admin", "timekeeping.read"))
                .andExpect(status().isBadRequest());
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B asScoped(B request, String perms, String schools) {
        return request.header("X-Tenant-ID", T).header("X-User-ID", "scoped-user").header("X-Roles", "lms.instructor")
                .header("X-Permissions", perms).header("X-Managed-EducationUnit-IDs", schools);
    }

    /** A tenant-wide admin (managed education units "*"): what these tests always meant. */
    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(B request, String user, String perms) {
        return request.header("X-Tenant-ID", T).header("X-User-ID", user).header("X-Managed-EducationUnit-IDs", "*")
                .header("X-Roles", "lms.instructor").header("X-Permissions", perms);
    }
}
