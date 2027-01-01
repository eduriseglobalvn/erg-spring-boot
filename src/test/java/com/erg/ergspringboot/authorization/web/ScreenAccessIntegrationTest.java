package com.erg.ergspringboot.authorization.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog.JobRole;
import com.erg.ergspringboot.authorization.catalog.PermissionUmbrellas;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Screen;
import com.erg.ergspringboot.authorization.catalog.ScreenRead;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * The screen catalog and the APIs must agree: whatever screen a role opens, every read that screen cannot do without
 * answers that role, over HTTP with a real sign-in and a real scope. And the other way round: a read the catalog says a
 * role may not make is refused, so the catalog is not stricter than the endpoint either.
 */
class ScreenAccessIntegrationTest extends AccessConsoleTestSupport {

    /** Screens without a read to call: a page closed for now, and the students' own portal in preview. */
    private static final Set<String> WITHOUT_READS = Set.of("admin.resources", "teacher.student_preview");

    /**
     * Older roles that hold view permissions for the whole company and reach no school: every school-bound read refuses
     * them for the scope, not for the permission. That is how they have always worked; nothing else may refuse them.
     */
    private static final Set<String> REACH_NO_SCHOOL = Set.of("role_director", "role_operations");

    private static final List<String> SCOPE_REFUSALS = List.of("SCHOOL_SCOPE_FORBIDDEN", "scope is not allowed");

    /**
     * Older rule, kept: a teacher placed on a school gets the homework of the classes they teach (timetable, homeroom,
     * assigned work), not of every class there. This seeded teacher teaches none.
     */
    private static final String HOMEWORK_OF_OWN_CLASSES_ONLY = "You can only access LMS data in managed centers/classes";

    private String center;
    private String school;
    private String classroom;

    @BeforeEach
    void seedAPlace() {
        center = unit("erg", "center", null);
        school = unit("erg", "school", center);
        classroom = classroom("erg", school);
        commit(() -> jdbc.update("insert into school_operational_profiles (school_id, tenant_id, school_type, onboarding_status)"
                + " values (?, 'erg', 'SECONDARY', 'ACTIVE')", school));
    }

    @Test
    void everyScreenNamesItsReads() {
        assertThat(ScreenCatalog.all().stream().filter(screen -> screen.reads().isEmpty()).map(Screen::code))
                .containsExactlyInAnyOrderElementsOf(WITHOUT_READS);
    }

    @Test
    void everyJobRoleLoadsEveryScreenItOpens() throws Exception {
        List<String> problems = new ArrayList<>();
        Set<String> covered = new TreeSet<>();
        for (JobRole job : JobRoleCatalog.all()) {
            for (String scopeType : job.scopeTypes()) {
                String person = staff(null);
                commit(() -> assign(person, "erg", job.role().id(), scopeType, place(scopeType)));
                check(job.role().id() + "@" + scopeType, job.role().id(), token(person), covered, problems);
            }
        }
        assertThat(problems).isEmpty();
        Set<String> expected = ScreenCatalog.all().stream().map(Screen::code).collect(Collectors.toCollection(TreeSet::new));
        assertThat(covered).as("every screen is opened by some role").isEqualTo(expected);
    }

    @Test
    void aCustomRoleNeverOpensAScreenThatCannotLoad() throws Exception {
        String admin = token(staff("role_super_admin"));
        List<String> problems = new ArrayList<>();
        Set<String> attendance = custom(admin, "Trợ giảng điểm danh", problems,
                "lms.class:view", "lms.attendance:view", "lms.attendance:write", "platform.portal:teacher");
        Set<String> homework = custom(admin, "Trợ giảng bài tập", problems, "lms.class:view", "lms.assignment:view",
                "lms.assignment:progress", "lms.report:view", "lms.grade:view", "lms.schedule:view", "lms.overview:view",
                "platform.portal:teacher");
        Set<String> office = custom(admin, "Văn phòng trường", problems, "platform.portal:admin", "lms.school:view", "lms.class:teachers",
                "lms.class_log:report", "hrm.timekeeping:teaching", "lms.student:view", "platform.self:view");
        Set<String> loose = custom(admin, "Thiếu quyền trường", problems, "platform.portal:admin", "platform.portal:teacher",
                "lms.class:teachers", "lms.report:view", "lms.grade:view", "lms.student_group:view", "hrm.timekeeping:view");

        assertThat(problems).isEmpty();
        assertThat(attendance).containsExactly("teacher.attendance", "teacher.students");
        assertThat(homework).containsExactly("teacher.assignments", "teacher.reports", "teacher.schedule", "teacher.scores",
                "teacher.students", "teacher.today");
        assertThat(office).containsExactly("admin.class_teachers", "admin.home", "admin.inbox", "admin.lesson_reports",
                "admin.schools", "admin.students", "admin.teaching_hours");
        assertThat(loose).as("no school list, no class list: nothing but the inbox").containsExactly("admin.inbox");
    }

    /** The read rights of 01/2027 open the three read-only screens and not the writes beside them. */
    @Test
    void lookingIsNotChanging() throws Exception {
        for (String roleId : List.of(JobRoleCatalog.PARTNER_PRINCIPAL, JobRoleCatalog.ACCOUNTANT)) {
            String person = staff(null);
            boolean atSchool = roleId.equals(JobRoleCatalog.PARTNER_PRINCIPAL);
            commit(() -> assign(person, "erg", roleId, atSchool ? "SCHOOL" : "TENANT", atSchool ? school : null));
            String token = token(person);
            assertThat(mutation("remindLessonReport(teacherIds: ['" + person + "'])", token)).as(roleId).contains("FORBIDDEN");
            assertThat(mutation("approveLessonLogWeek(input: {teacherId: '" + person + "', schoolId: '" + school
                    + "', weekStart: '2027-01-04'}) { locked }", token)).as(roleId).contains("FORBIDDEN");
            assertThat(mutation("setSchoolTeacherClasses(input: {schoolId: '" + school + "', teacherUserId: '" + person
                    + "', classIds: ['" + classroom + "']})", token)).as(roleId).contains("ACCESS_DENIED");
            for (String action : List.of("close", "reopen")) {
                int status = mockMvc.perform(post("/api/v1/timekeeping/admin/teaching/months/2026-12/" + action)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content("{}"))
                        .andReturn().getResponse().getStatus();
                assertThat(status).as(roleId + " " + action).isEqualTo(403);
            }
        }
    }

    private String mutation(String field, String token) throws Exception {
        var result = mockMvc.perform(post("/api/v1/graphql").contentType(MediaType.APPLICATION_JSON)
                .content("{\"operationName\":\"Probe\",\"query\":\"mutation Probe { " + field.replace("'", "\\\"") + " }\"}")
                .header("Authorization", "Bearer " + token)).andReturn();
        if (result.getRequest().isAsyncStarted()) result = mockMvc.perform(asyncDispatch(result)).andReturn();
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private Set<String> custom(String admin, String label, List<String> problems, String... switches) throws Exception {
        Answer created = call(HttpMethod.POST, "/roles", admin, "{\"label\":\"" + label + "\",\"scopeTypes\":[\"SCHOOL\"],\"actions\":[\""
                + String.join("\",\"", switches) + "\"]}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String roleId = created.read("$.data.role.id");
        String person = staff(null);
        assertThat(grant(admin, "USER", person, roleId, "SCHOOL", school, null).status()).isEqualTo(201);
        Set<String> open = new TreeSet<>();
        check(label, roleId, token(person), open, problems);
        return open;
    }

    /** Calls every read of the catalog once as this person and compares with what the catalog promises. */
    private void check(String who, String roleId, String token, Set<String> opened, List<String> problems) throws Exception {
        Answer mine = get("/me/access", token);
        Set<String> held = new HashSet<>(mine.<List<String>>read("$.data.permissions"));
        List<String> open = mine.read("$.data.screens");
        opened.addAll(open);
        Map<ScreenRead, String> refusals = new HashMap<>();
        for (Screen screen : ScreenCatalog.all()) {
            for (ScreenRead read : screen.reads()) {
                // An inbox belongs to a portal: without the portal's gate there is nobody to ask for it.
                if (!PermissionUmbrellas.holds(held, screen.portal().gate())) continue;
                if (!refusals.containsKey(read)) refusals.put(read, refusal(read, token));
            }
        }
        refusals.forEach((read, refusal) -> {
            if (!read.allows(held) && refusal.isEmpty()) problems.add(who + " may call " + read.api() + " though the catalog says no");
        });
        for (Screen screen : ScreenCatalog.all()) {
            if (!open.contains(screen.code())) continue;
            for (ScreenRead read : screen.reads()) {
                String refusal = refusals.get(read);
                boolean onlyScope = REACH_NO_SCHOOL.contains(roleId) && SCOPE_REFUSALS.stream().anyMatch(refusal::contains);
                boolean ownClassesOnly = who.equals("role_lms_teacher@SCHOOL") && read.api().equals("lms.teacherHomeworkWorkspace")
                        && refusal.contains(HOMEWORK_OF_OWN_CLASSES_ONLY);
                if (!refusal.isEmpty() && !onlyScope && !ownClassesOnly) problems.add(who + " opens " + screen.code() + " but " + read.api() + " -> " + refusal);
            }
            screen.widgets().stream().filter(widget -> widget.openTo(held)).flatMap(widget -> widget.reads().stream()).forEach(read -> {
                String refusal = refusal(read, token);
                if (!refusal.isEmpty()) problems.add(who + " sees a chart of " + screen.code() + " but " + read.api() + " -> " + refusal);
            });
        }
    }

    /** Empty when the read answers; otherwise what it said. Anything but a full answer counts, a bad request too. */
    private String refusal(ScreenRead read, String token) {
        try {
            MockHttpServletRequestBuilder request = read.api().startsWith("GET ")
                    ? MockMvcRequestBuilders.get(address(read.api().substring(4)))
                    : post("/api/v1/graphql").contentType(MediaType.APPLICATION_JSON).content(document(read.api()));
            var result = mockMvc.perform(request.header("Authorization", "Bearer " + token)).andReturn();
            if (result.getRequest().isAsyncStarted()) result = mockMvc.perform(asyncDispatch(result)).andReturn();
            var response = result.getResponse();
            String body = response.getContentAsString(StandardCharsets.UTF_8);
            boolean answered = response.getStatus() == 200 && (read.api().startsWith("GET ") || !body.contains("\"errors\":["));
            return answered ? "" : response.getStatus() + " " + body.substring(0, Math.min(300, body.length()));
        } catch (Exception failure) {
            throw new IllegalStateException(read.api(), failure);
        }
    }

    private String address(String path) {
        String month = YearMonth.now().toString();
        String url = path.replace("{month}", month);
        return switch (url) {
            case "/api/v1/timekeeping/admin/timesheet" -> url + "?schoolId=" + school + "&period=" + month;
            case "/api/v1/timekeeping/admin/school-punches" -> url + "?date=" + LocalDate.now();
            case "/api/v1/timekeeping/admin/sites" -> url + "?schoolId=" + school;
            case "/api/v1/timekeeping/me/month" -> url + "?period=" + month;
            default -> url;
        };
    }

    private String document(String api) {
        String week = LocalDate.now().with(java.time.DayOfWeek.MONDAY).toString();
        String range = "from: '" + week + "', to: '" + week + "'";
        String field = switch (api) {
            case "lcms.schoolDirectory" -> "schoolDirectory(input: {page: 0, size: 200}) { totalItems }";
            case "lcms.schoolOverviews" -> "schoolOverviews { id }";
            case "lcms.schoolOperations" -> "schoolOperations(input: {schoolId: '" + school + "'}) { school { id } }";
            case "lcms.schoolStudents" -> "schoolStudents(input: {schoolId: '" + school + "', page: 0, size: 20}) { totalItems }";
            case "lcms.schoolClassTeachers" -> "schoolClassTeachers(input: {schoolId: '" + school + "'}) { assignments { classId } }";
            case "lms.trainingMonitor" -> "trainingMonitor(schoolId: '" + school + "', weeks: 12) { topics }";
            case "lms.classWorkspace" -> "classWorkspace(input: {classId: '" + classroom + "', page: 0, size: 50}) { tenantId }";
            case "lms.classRosters" -> "classRosters(classIds: ['" + classroom + "']) { id }";
            case "lms.classScoreBoard" -> "classScoreBoard(input: {classId: '" + classroom + "'}) { classId }";
            case "lms.studentGroups" -> "studentGroups(input: {classId: null}) { tenantId }";
            case "lcms.teachingCalendarWorkspace" -> "teachingCalendarWorkspace(input: {" + range + "}) { tenantId }";
            case "lcms.teachingScheduleOverviewSchools" -> "teachingScheduleOverviewSchools(weekStart: '" + week + "', page: 0, size: 50) { total }";
            case "lcms.teachingScheduleOverviewTeachers" -> "teachingScheduleOverviewTeachers(weekStart: '" + week + "', page: 0, size: 50) { total }";
            case "lms.myTeachingCalendar" -> "myTeachingCalendar(input: {" + range + "}) { tenantId }";
            case "lms.teacherDayPeriods" -> "teacherDayPeriods(date: '" + week + "') { eventId }";
            case "lms.lessonLogTeacherWeek" -> "lessonLogTeacherWeek(weekStart: '" + week + "') { weekStart }";
            case "lms.lessonReportMatrix" -> "lessonReportMatrix(weekStart: '" + week + "') { weekStart }";
            case "lms.lessonLogReview" -> "lessonLogReview(weekStart: '" + week + "') { teacherId }";
            case "lms.lessonLogReopenRequests" -> "lessonLogReopenRequests { teacherId }";
            case "lms.teacherHomeworkWorkspace" -> "teacherHomeworkWorkspace(input: {academicClassId: '" + classroom + "'}) { tenantId }";
            case "lcms.questionBankWorkspace" -> "questionBankWorkspace(input: {page: 0, size: 20}) { tenantId }";
            case "elearning.selfPracticeTopics" -> "selfPracticeTopics { subjectId }";
            case "elearning.discussionModerationClasses" -> "discussionModerationClasses { id }";
            case "elearning.leaderboardClasses" -> "leaderboardClasses { id }";
            case "elearning.rankSettings" -> "rankSettings { rankPaused }";
            case "elearning.chatSupportQueue" -> "chatSupportQueue { id }";
            default -> throw new IllegalStateException("Write the call for the new read " + api + " here");
        };
        String root = api.substring(0, api.indexOf('.'));
        return "{\"operationName\":\"Probe\",\"query\":\"query Probe { " + root + " { " + field.replace("'", "\\\"") + " } }\"}";
    }

    private String place(String scopeType) {
        return switch (scopeType) {
            case "TENANT" -> null;
            case "CENTER" -> center;
            case "SCHOOL" -> school;
            case "CLASS" -> classroom;
            default -> throw new IllegalStateException(scopeType);
        };
    }
}
