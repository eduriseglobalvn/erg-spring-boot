package com.erg.ergspringboot.authorization.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Giám đốc looks at every school of the tenant and acts on none of them: the reach grew, the permissions did not. */
class DirectorReachIntegrationTest extends AccessConsoleTestSupport {

    private static final String DIRECTORY = "query Probe { lcms { schoolDirectory(input: {page: 0, size: 500}) { items { id } } } }";

    private String school;
    private String foreignSchool;
    private String classroom;
    private String teacher;

    @BeforeEach
    void seedATaughtPeriodNobodyConfirmed() {
        school = operatingSchool("erg");
        foreignSchool = operatingSchool("tenant-other");
        classroom = classroom("erg", school);
        teacher = staff("role_lms_teacher");
        String event = UUID.randomUUID().toString();
        commit(() -> {
            jdbc.update("insert into curriculum_subjects (id, created_at, updated_at, tenant_id, code, name)"
                    + " values (?, now(), now(), 'erg', ?, 'Tin')", event, event.substring(0, 20));
            jdbc.update("insert into teaching_schedule_batches (id, tenant_id, school_id, apply_from, repeat_weeks)"
                    + " values (?, 'erg', ?, current_date, 1)", event, school);
            jdbc.update("insert into teaching_schedule_events (id, tenant_id, batch_id, school_id, academic_class_id, subject_id,"
                    + " start_at, end_at, weekday, period_start, period_count, status, created_at) values (?, 'erg', ?, ?, ?, ?,"
                    + " now() - interval '3 days', now() - interval '3 days' + interval '45 minutes', 1, 1, 1, 'PUBLISHED', now() - interval '9 days')",
                    event, event, school, classroom, event);
            jdbc.update("insert into teaching_schedule_event_teachers (id, tenant_id, event_id, teacher_user_id, role)"
                    + " values (?, 'erg', ?, ?, 'MAIN')", UUID.randomUUID().toString(), event, teacher);
        });
    }

    @Test
    void readsEverySchoolOfTheTenantHoweverTheRoleWasGiven() throws Exception {
        for (String director : List.of(legacy("role_director"), staff("role_director"))) {
            String token = token(director);
            assertThat(schools(token)).contains(school).doesNotContain(foreignSchool);
            for (String path : List.of("today", "teaching/periods", "timesheet?schoolId=" + school + "&period=2027-01")) {
                assertThat(read("/api/v1/timekeeping/admin/" + path, token)).as(path).isEqualTo(200);
            }
            assertThat(graphql("query Probe { lcms { teachingCalendarWorkspace(input: {from: '2027-01-04', to: '2027-01-10'})"
                    + " { tenantId } } }", token)).doesNotContain("errors");
        }
    }

    @Test
    void theReachStopsWhereAnotherRoleOrASchoolGrantSaysSo() throws Exception {
        String teaches = legacy("role_director");
        commit(() -> jdbc.update("insert into user_roles (user_id, role_id) values (?, 'role_lms_teacher')", teaches));
        assertThat(schools(token(teaches))).as("a director who teaches is not a teacher of every school").isEmpty();

        String oneSchool = staff(null);
        String other = operatingSchool("erg");
        commit(() -> assign(oneSchool, "erg", "role_director", "SCHOOL", school));
        assertThat(schools(token(oneSchool))).contains(school).doesNotContain(other);
    }

    @Test
    void stillWritesNothingNew() throws Exception {
        String token = token(legacy("role_director"));
        for (String mutation : List.of(
                "approveLessonLogWeek(input: {teacherId: 'TEACHER', schoolId: 'SCHOOL', weekStart: '2027-01-04'}) { schoolId }",
                "reopenLessonLogWeek(input: {teacherId: 'TEACHER', schoolId: 'SCHOOL', weekStart: '2027-01-04'}) { schoolId }",
                "declineLessonLogReopen(input: {teacherId: 'TEACHER', schoolId: 'SCHOOL', weekStart: '2027-01-04'}) { schoolId }",
                "requestLessonLogReopen(weekStart: '2027-01-04', schoolId: 'SCHOOL', reason: 'x') { schoolId }",
                "updateLessonLogEntry(input: {eventId: 'x', date: '2027-01-04', periodNo: 1, actualPeriod: 1}) { eventId }",
                "confirmLessonLogWeek(weekStart: '2027-01-04') { taught }",
                "saveAttendanceAndLog(input: {eventId: 'x', date: '2027-01-04', periodNo: 1,"
                        + " records: [{studentId: 'x', status: 'x'}], actualPeriod: 1}) { eventId }",
                "assignSchoolPeriodTemplate(schoolId: 'SCHOOL', templateId: 'x', effectiveFrom: '2027-01-04') { schoolId }",
                "saveSchoolPeriodTimes(input: {schoolId: 'SCHOOL', effectiveFrom: '2027-01-04', name: 'x',"
                        + " slots: [{periodNo: 1, session: MORNING}]}) { schoolId }",
                "saveTeachingPeriodTemplate(input: {name: 'x', slots: [{periodNo: 1, session: MORNING}]}) { id }",
                "upsertSchoolTravelTime(schoolAId: 'SCHOOL', schoolBId: 'x', minutes: 1) { minutes }",
                "deleteSchoolTravelTime(schoolAId: 'SCHOOL', schoolBId: 'x')",
                "updateTeachingScheduleLoadSettings(loadWarn: 1, loadMax: 1) { loadWarn }",
                "deleteGradebookScore(input: {classId: 'CLASS', studentId: 'x', subjectId: 'x', columnId: 'x'})",
                "upsertAttendance(input: {classId: 'CLASS', studentId: 'x', subjectId: 'x', attendanceDate: '2027-01-04',"
                        + " lessonIndex: 1, status: 'x'}) { id }",
                "upsertGradebookScore(input: {classId: 'CLASS', studentId: 'x', subjectId: 'x', columnId: 'x', label: 'x',"
                        + " maxScore: 1, kind: 'x', score: 1}) { studentId }",
                "upsertGradebookStudentNote(input: {classId: 'CLASS', subjectId: 'x', studentId: 'x'}) { studentId }",
                "upsertClassStudentRemark(input: {classId: 'CLASS', studentId: 'x', remark: 'x'}) { studentId }")) {
            String answer = graphql("mutation Probe { " + mutation.replace("SCHOOL", school).replace("CLASS", classroom)
                    .replace("TEACHER", teacher) + " }", token);
            assertThat(answer).as(mutation).containsAnyOf("\"FORBIDDEN\"", "\"ACCESS_DENIED\"");
        }
    }

    /** timekeeping.approve, the one write right of the role, also opens this reminder; its reach stays what it was. */
    @Test
    void remindsNoTeacherOfASchoolItOnlyLooksAt() throws Exception {
        String remind = "mutation Probe { remindLessonReport(teacherIds: ['" + teacher + "']) }";
        String matrix = "query Probe { lms { lessonReportMatrix(weekStart: '" + LocalDate.now().minusDays(3).with(java.time.DayOfWeek.MONDAY)
                + "') { rows { teacherId } } } }";
        String director = token(legacy("role_director"));
        assertThat(graphql(matrix, director)).contains(teacher);
        assertThat(graphql(remind, director)).contains("\"remindLessonReport\":0");

        String ofThisSchool = legacy("role_director");
        commit(() -> jdbc.update("insert into user_access_scopes (id, user_id, education_unit_id, role, modules, created_at, updated_at)"
                + " values (?, ?, ?, 'director', 'lms', now(), now())", UUID.randomUUID().toString(), ofThisSchool, school));
        assertThat(graphql(remind, token(ofThisSchool))).as("a school given by hand still counts").contains("\"remindLessonReport\":1");
    }

    private String operatingSchool(String tenant) {
        String id = unit(tenant, "school", null);
        commit(() -> jdbc.update("insert into school_operational_profiles (school_id, tenant_id, school_type, onboarding_status)"
                + " values (?, ?, 'SECONDARY', 'ACTIVE')", id, tenant));
        return id;
    }

    private String legacy(String roleId) {
        String id = staff(null);
        commit(() -> jdbc.update("insert into user_roles (user_id, role_id) values (?, ?)", id, roleId));
        return id;
    }

    private List<String> schools(String token) throws Exception {
        return JsonPath.read(graphql(DIRECTORY, token), "$.data.lcms.schoolDirectory.items[*].id");
    }

    private int read(String path, String token) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get(path).header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus();
    }
}
