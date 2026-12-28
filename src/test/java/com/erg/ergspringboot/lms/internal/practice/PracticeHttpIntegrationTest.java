package com.erg.ergspringboot.lms.internal.practice;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

/** The API the ERG Practice desktop app talks to: practice assignments, hand-ins and the holiday look. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("postgresAvailable")
class PracticeHttpIntegrationTest {

    private static final String TENANT = "tenant-practice-it";
    private static final String BASE = "/api/v1/lms/practice";
    private static final String TEACHER = "usr-practice-teacher";
    private static final String STUDENT = "lms.assignment.read_self,lms.assignment.submit";

    @TempDir static Path files;

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
        registry.add("erg.timekeeping.photos.local-root", files::toString);
    }

    static boolean postgresAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String userId, String permission) {
        return request.header("X-Tenant-ID", TENANT).header("X-User-ID", userId)
                .header("X-Roles", permission.equals("*") ? "system.super_admin" : "tester").header("X-Permissions", permission)
                .contentType("application/json");
    }

    @Test
    void aTeacherAssignsAnExamAndOnlyStudentsOfThatClassSeeIt() throws Exception {
        seed();
        // A student holds none of the teacher permissions.
        mockMvc.perform(as(post(BASE + "/assignments"), "usr-practice-a", STUDENT).content(create("training", "")))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("homework", "")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("training", "").replace("class-practice", "nope")))
                .andExpect(status().isNotFound());

        String id = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("training", "")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].title").value("Word cơ bản"))
                .andExpect(jsonPath("$.data[0].classId").value("class-practice"))
                .andExpect(jsonPath("$.data[0].className").value("Practice 6A"))
                .andExpect(jsonPath("$.data[0].app").value("word"))
                .andExpect(jsonPath("$.data[0].kind").value("training"))
                .andExpect(jsonPath("$.data[0].closed").value(false))
                .andExpect(jsonPath("$.data[0].studentCount").value(2))
                .andExpect(jsonPath("$.data[0].submittedCount").value(0))
                .andReturn().getResponse().getContentAsString());
        // The same exam to the same class again is numbered, as quiz assignments are.
        mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("training", "")))
                .andExpect(jsonPath("$.data[0].title").value("Word cơ bản (2)"));
        mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("testing", "")))
                .andExpect(jsonPath("$.data[0].title").value("Word cơ bản (3)"));
        // Not open yet: the teacher sees it, the student does not.
        mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*")
                        .content(create("training", ",\"title\":\"Sắp mở\",\"openAt\":\"2999-01-01T00:00:00Z\"")))
                .andExpect(jsonPath("$.data[0].title").value("Sắp mở"));

        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].title", contains("Word cơ bản (3)", "Word cơ bản (2)", "Word cơ bản")))
                .andExpect(jsonPath("$.data[2].id").value(id))
                .andExpect(jsonPath("$.data[2].examId").value("exam-word-1"))
                .andExpect(jsonPath("$.data[2].teacherName").value("Cô Practice"))
                .andExpect(jsonPath("$.data[2].className").value("Practice 6A"))
                .andExpect(jsonPath("$.data[2].taskCount").value(2))
                .andExpect(jsonPath("$.data[2].passScore").value(700))
                .andExpect(jsonPath("$.data[2].attemptCount").value(0))
                .andExpect(jsonPath("$.data[2].bestScore").doesNotExist())
                .andExpect(jsonPath("$.data[2].retakeGranted").value(false));
        // A student of another class neither sees it nor may hand in.
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-other", STUDENT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-other", STUDENT).content(attempt("o1", 900, true)))
                .andExpect(status().isForbidden());

        // Every teacher route refuses a student, and a teacher without the class is refused by scope.
        mockMvc.perform(as(get(BASE + "/assignments"), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/students/stu-practice-a/attempts", id), "usr-practice-a", STUDENT))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/students/stu-practice-a/retake", id), "usr-practice-a", STUDENT))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(patch(BASE + "/assignments/{id}", id), "usr-practice-a", STUDENT).content("{\"closed\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(delete(BASE + "/assignments/{id}", id), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), "usr-practice-stranger", "lms.assignment.progress.read"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE + "/assignments"), "usr-practice-stranger", "lms.assignment.progress.read"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));

        mockMvc.perform(as(get(BASE + "/assignments").param("classId", "class-practice"), TEACHER, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].title", contains("Sắp mở", "Word cơ bản (3)", "Word cơ bản (2)", "Word cơ bản")));
        mockMvc.perform(as(get(BASE + "/assignments"), TEACHER, "*")).andExpect(jsonPath("$.data", hasSize(4)));
        // Deleted: gone for both sides.
        mockMvc.perform(as(delete(BASE + "/assignments/{id}", id), TEACHER, "*")).andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT)).andExpect(jsonPath("$.data", hasSize(2)));
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), TEACHER, "*")).andExpect(status().isNotFound());
    }

    @Test
    void trainingCountsTheBestScoreAndTheSameHandInTwiceIsStoredOnce() throws Exception {
        seed();
        String id = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("training", "")))
                .andReturn().getResponse().getContentAsString());
        String attemptId = id(mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT)
                        .content(attempt("c1", 800, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.late").value(false))
                .andExpect(jsonPath("$.data.attemptCount").value(1))
                .andExpect(jsonPath("$.data.bestScore").value(800))
                .andReturn().getResponse().getContentAsString());
        // The app retries: the stored hand-in answers, even with other numbers in the body.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("c1", 100, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(attemptId))
                .andExpect(jsonPath("$.data.attemptCount").value(1))
                .andExpect(jsonPath("$.data.latestScore").value(800));
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("c2", 400, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attemptCount").value(2))
                .andExpect(jsonPath("$.data.bestScore").value(800))
                .andExpect(jsonPath("$.data.latestScore").value(400));

        // Out of range or inconsistent results are refused.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("c3", 1001, true)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT)
                        .content(attempt("c3", 500, true).replace("\"correctCount\":1", "\"correctCount\":2")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT)
                        .content(attempt("c3", 500, true).replace("2027-01-15T08:00:00+07:00", "yesterday")))
                .andExpect(status().isBadRequest());
        // A teacher account is not a student.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), TEACHER, "*").content(attempt("t1", 500, true)))
                .andExpect(status().isForbidden());

        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT))
                .andExpect(jsonPath("$.data[0].attemptCount").value(2))
                .andExpect(jsonPath("$.data[0].bestScore").value(800))
                .andExpect(jsonPath("$.data[0].latestScore").value(400));
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), TEACHER, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assignment.id").value(id))
                .andExpect(jsonPath("$.data.assignment.submittedCount").value(1))
                .andExpect(jsonPath("$.data.assignment.passedCount").value(1))
                .andExpect(jsonPath("$.data.students[*].studentId", contains("stu-practice-a", "stu-practice-b")))
                .andExpect(jsonPath("$.data.students[0].studentName").value("HS a"))
                .andExpect(jsonPath("$.data.students[0].attemptCount").value(2))
                .andExpect(jsonPath("$.data.students[0].bestScore").value(800))
                .andExpect(jsonPath("$.data.students[0].latestScore").value(400))
                .andExpect(jsonPath("$.data.students[0].countedScore").value(800))
                .andExpect(jsonPath("$.data.students[0].passed").value(true))
                .andExpect(jsonPath("$.data.students[0].late").value(false))
                .andExpect(jsonPath("$.data.students[0].retakeGranted").value(false))
                .andExpect(jsonPath("$.data.students[1].attemptCount").value(0))
                .andExpect(jsonPath("$.data.students[1].countedScore").doesNotExist());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/students/stu-practice-a/attempts", id), TEACHER, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].clientAttemptId", contains("c2", "c1")))
                .andExpect(jsonPath("$.data[1].id").value(attemptId))
                .andExpect(jsonPath("$.data[1].score").value(800))
                .andExpect(jsonPath("$.data[1].durationSeconds").value(1800))
                .andExpect(jsonPath("$.data[1].tasks", hasSize(2)))
                .andExpect(jsonPath("$.data[1].tasks[0].taskId").value("p1-t1"))
                .andExpect(jsonPath("$.data[1].tasks[0].skill").value("Định dạng đoạn"))
                .andExpect(jsonPath("$.data[1].tasks[0].correct").value(true))
                .andExpect(jsonPath("$.data[1].tasks[1].reason").value("Sai cỡ chữ"));
        // Training never needs a retake.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/students/stu-practice-a/retake", id), TEACHER, "*"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aTestTakesOneHandInUntilTheTeacherGrantsARetakeAndThenTheNewestCounts() throws Exception {
        seed();
        String id = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("testing", "")))
                .andReturn().getResponse().getContentAsString());
        // Nothing handed in yet: there is no retake to give.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/students/stu-practice-a/retake", id), TEACHER, "*"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("t1", 800, true)))
                .andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("t2", 900, true)))
                .andExpect(status().isConflict());
        // The other student of the class still has their own hand-in.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-b", STUDENT).content(attempt("b1", 300, false)))
                .andExpect(status().isOk());

        mockMvc.perform(as(post(BASE + "/assignments/{id}/students/stu-practice-a/retake", id), TEACHER, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.studentId").value("stu-practice-a"))
                .andExpect(jsonPath("$.data.retakeGranted").value(true));
        // One grant at a time.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/students/stu-practice-a/retake", id), TEACHER, "*"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT))
                .andExpect(jsonPath("$.data[0].retakeGranted").value(true));
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-b", STUDENT))
                .andExpect(jsonPath("$.data[0].retakeGranted").value(false));
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), TEACHER, "*"))
                .andExpect(jsonPath("$.data.students[0].retakeGranted").value(true))
                .andExpect(jsonPath("$.data.students[0].countedScore").value(800));

        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("t2", 500, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attemptCount").value(2))
                .andExpect(jsonPath("$.data.bestScore").value(800))
                .andExpect(jsonPath("$.data.latestScore").value(500));
        // The grant is used up.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("t3", 900, true)))
                .andExpect(status().isConflict());
        // After a retake the newest hand-in counts, although it is lower.
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), TEACHER, "*"))
                .andExpect(jsonPath("$.data.assignment.submittedCount").value(2))
                .andExpect(jsonPath("$.data.assignment.passedCount").value(0))
                .andExpect(jsonPath("$.data.students[0].attemptCount").value(2))
                .andExpect(jsonPath("$.data.students[0].bestScore").value(800))
                .andExpect(jsonPath("$.data.students[0].countedScore").value(500))
                .andExpect(jsonPath("$.data.students[0].passed").value(false))
                .andExpect(jsonPath("$.data.students[0].retakeGranted").value(false))
                .andExpect(jsonPath("$.data.students[1].countedScore").value(300));
    }

    @Test
    void aHandInAfterTheDeadlineIsLateAndAClosedAssignmentTakesNone() throws Exception {
        seed();
        String id = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*")
                        .content(create("training", ",\"dueAt\":\"2020-01-01T00:00:00Z\"")))
                .andExpect(jsonPath("$.data[0].dueAt").value("2020-01-01T00:00:00Z"))
                .andReturn().getResponse().getContentAsString());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("l1", 600, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.late").value(true));
        mockMvc.perform(as(get(BASE + "/assignments/{id}/progress", id), TEACHER, "*"))
                .andExpect(jsonPath("$.data.students[0].late").value(true));

        mockMvc.perform(as(patch(BASE + "/assignments/{id}", id), TEACHER, "*").content("{\"closed\":true,\"title\":\"Đã khoá\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.title").value("Đã khoá"))
                .andExpect(jsonPath("$.data.dueAt").value("2020-01-01T00:00:00Z"));
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT))
                .andExpect(jsonPath("$.data[0].closed").value(true));
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("l2", 700, true)))
                .andExpect(status().isConflict());
        // A retry of what was stored before closing still answers.
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("l1", 600, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.late").value(true));

        // Reopened with the deadline removed: on time again.
        mockMvc.perform(as(patch(BASE + "/assignments/{id}", id), TEACHER, "*").content("{\"closed\":false,\"dueAt\":\"\"}"))
                .andExpect(jsonPath("$.data.closed").value(false))
                .andExpect(jsonPath("$.data.dueAt").doesNotExist());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("l2", 700, true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.late").value(false))
                .andExpect(jsonPath("$.data.attemptCount").value(2));
    }

    @Test
    void anExamPackageIsHandedOutOnlyToStudentsWhoMayStartNow() throws Exception {
        seed();
        byte[] first = zip("first");
        byte[] second = zip("second");
        String exam = BASE + "/exams/exam-word-1/package";
        // Replacing an exam reaches every class, so assigning rights are not enough.
        mockMvc.perform(upload(exam, first, TEACHER, "lms.assignment.create")).andExpect(status().isForbidden());
        mockMvc.perform(upload(exam, first, "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(upload(exam, "not a zip".getBytes(), TEACHER, "lms.manage")).andExpect(status().isBadRequest());
        mockMvc.perform(upload(BASE + "/exams/bad.id/package", first, TEACHER, "lms.manage")).andExpect(status().isBadRequest());

        String training = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("training", "")))
                .andReturn().getResponse().getContentAsString());
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT))
                .andExpect(jsonPath("$.data[0].packageVersion").doesNotExist());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", training), "usr-practice-a", STUDENT)).andExpect(status().isNotFound());

        mockMvc.perform(upload(exam, first, TEACHER, "lms.manage")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(sha256(first)))
                .andExpect(jsonPath("$.data.size").value(first.length));
        mockMvc.perform(as(get(BASE + "/exams"), TEACHER, "lms.assignment.create")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1))).andExpect(jsonPath("$.data[0].title").value("Word cơ bản"))
                .andExpect(jsonPath("$.data[0].minutes").value(50));
        mockMvc.perform(as(get(BASE + "/exams"), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        // Another tenant sees none of it.
        mockMvc.perform(get(BASE + "/exams").header("X-Tenant-ID", "tenant-practice-else").header("X-User-ID", TEACHER)
                        .header("X-Roles", "tester").header("X-Permissions", "lms.assignment.create"))
                .andExpect(jsonPath("$.data", hasSize(0)));
        mockMvc.perform(as(get(BASE + "/me/assignments"), "usr-practice-a", STUDENT))
                .andExpect(jsonPath("$.data[0].packageVersion").value(sha256(first)))
                .andExpect(jsonPath("$.data[0].packageSize").value(first.length));
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", training), "usr-practice-a", STUDENT))
                .andExpect(status().isOk()).andExpect(content().bytes(first));
        // Published again: the next start gets the new one.
        mockMvc.perform(upload(exam, second, TEACHER, "lms.manage")).andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", training), "usr-practice-a", STUDENT)).andExpect(content().bytes(second));

        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", training), "usr-practice-other", STUDENT)).andExpect(status().isForbidden());
        String later = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*")
                        .content(create("testing", ",\"openAt\":\"2999-01-01T00:00:00Z\""))).andReturn().getResponse().getContentAsString());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", later), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());

        // A test is not handed out again once it is handed in, unless the teacher grants a retake.
        String test = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("testing", "")))
                .andReturn().getResponse().getContentAsString());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", test), "usr-practice-a", STUDENT).content(attempt("t1", 500, false)))
                .andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", test), "usr-practice-a", STUDENT)).andExpect(status().isConflict());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", test), "usr-practice-b", STUDENT)).andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/assignments/{id}/students/stu-practice-a/retake", test), TEACHER, "*")).andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", test), "usr-practice-a", STUDENT)).andExpect(status().isOk());
        mockMvc.perform(as(patch(BASE + "/assignments/{id}", training), TEACHER, "*").content("{\"closed\":true}")).andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", training), "usr-practice-a", STUDENT)).andExpect(status().isConflict());
    }

    @Test
    void aStudentSendsTheFinishedDocumentsOnceAndTheTeacherOpensThem() throws Exception {
        seed();
        String id = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*").content(create("testing", "")))
                .andReturn().getResponse().getContentAsString());
        String mine = BASE + "/assignments/" + id + "/attempts/t1/files";
        byte[] work = zip("my work");
        mockMvc.perform(upload(mine, work, "usr-practice-a", STUDENT)).andExpect(status().isNotFound()); // nothing handed in yet
        mockMvc.perform(as(post(BASE + "/assignments/{id}/attempts", id), "usr-practice-a", STUDENT).content(attempt("t1", 500, false)))
                .andExpect(status().isOk());
        String attempts = BASE + "/assignments/" + id + "/students/stu-practice-a/attempts";
        String attemptId = id(mockMvc.perform(as(get(attempts), TEACHER, "*")).andExpect(jsonPath("$.data[0].fileSize").doesNotExist())
                .andReturn().getResponse().getContentAsString());
        String file = BASE + "/assignments/" + id + "/attempts/" + attemptId + "/files";
        mockMvc.perform(as(get(file), TEACHER, "*")).andExpect(status().isNotFound());

        mockMvc.perform(upload(mine, "no zip".getBytes(), "usr-practice-a", STUDENT)).andExpect(status().isBadRequest());
        mockMvc.perform(upload(mine, work, "usr-practice-b", STUDENT)).andExpect(status().isNotFound()); // somebody else's hand-in
        mockMvc.perform(upload(mine, work, "usr-practice-a", STUDENT)).andExpect(status().isOk());
        mockMvc.perform(upload(mine, zip("changed afterwards"), "usr-practice-a", STUDENT)).andExpect(status().isOk());

        mockMvc.perform(as(get(attempts), TEACHER, "*")).andExpect(jsonPath("$.data[0].fileSize").value(work.length));
        mockMvc.perform(as(get(file), TEACHER, "*")).andExpect(status().isOk()).andExpect(content().bytes(work));
        mockMvc.perform(as(get(file), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(file), "usr-practice-stranger", "lms.assignment.progress.read")).andExpect(status().isForbidden());
    }

    @Test
    void theHolidayLookIsPublicFollowsTheDateAndOnlyOperatorsEditIt() throws Exception {
        String current = "/api/v1/public/app-themes/current";
        // No header at all: the sign-in screen of the app asks before anybody is logged in.
        mockMvc.perform(get(current)).andExpect(status().isOk());
        // A yearly look that wraps over New Year, asked from both sides of it.
        mockMvc.perform(get(current).param("date", "2026-12-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.theme.code").value("NEW_YEAR"))
                .andExpect(jsonPath("$.data.theme.name").value("Năm mới"))
                .andExpect(jsonPath("$.data.theme.greeting").value("Chúc mừng năm mới"))
                .andExpect(jsonPath("$.data.theme.motif").value("firework"))
                .andExpect(jsonPath("$.data.theme.colors", contains("#1D4ED8", "#7C3AED", "#F59E0B")))
                .andExpect(jsonPath("$.data.theme.startDate").value("2026-12-28"))
                .andExpect(jsonPath("$.data.theme.endDate").value("2027-01-03"));
        mockMvc.perform(get(current).param("date", "2031-01-02"))
                .andExpect(jsonPath("$.data.theme.code").value("NEW_YEAR"))
                .andExpect(jsonPath("$.data.theme.startDate").value("2030-12-28"))
                .andExpect(jsonPath("$.data.theme.endDate").value("2031-01-03"));
        // A dated look.
        mockMvc.perform(get(current).param("date", "2027-02-06"))
                .andExpect(jsonPath("$.data.theme.code").value("TET_2027"))
                .andExpect(jsonPath("$.data.theme.greeting").value("Chúc mừng năm mới Đinh Mùi"))
                .andExpect(jsonPath("$.data.theme.startDate").value("2027-01-30"))
                .andExpect(jsonPath("$.data.theme.endDate").value("2027-02-12"));
        mockMvc.perform(get(current).param("date", "2029-02-06")).andExpect(jsonPath("$.data.theme").doesNotExist());
        mockMvc.perform(get(current).param("date", "2027-06-15"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.theme").doesNotExist());
        mockMvc.perform(get(current).param("date", "15/06/2027")).andExpect(status().isBadRequest());

        String admin = "/api/v1/admin/app-themes";
        String body = """
                {"code":"SCHOOL_DAY","name":"Ngày hội trường","greeting":"Chào mừng ngày hội","motif":"star",
                 "colors":["#112233","#445566","#778899"],"startDate":"2027-06-10","endDate":"2027-06-20","priority":5}
                """;
        mockMvc.perform(get(admin)).andExpect(status().isUnauthorized());
        mockMvc.perform(as(get(admin), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(post(admin), TEACHER, "lms.assignment.create,platform.read").content(body)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(admin), TEACHER, "operations.manage")).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(10)));
        mockMvc.perform(as(post(admin), TEACHER, "*").content(body.replace("#112233", "red"))).andExpect(status().isBadRequest());
        String id = id(mockMvc.perform(as(post(admin), TEACHER, "operations.manage").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("SCHOOL_DAY"))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.repeatYearly").value(false))
                .andReturn().getResponse().getContentAsString());
        mockMvc.perform(as(post(admin), TEACHER, "*").content(body)).andExpect(status().isConflict());
        mockMvc.perform(get(current).param("date", "2027-06-15")).andExpect(jsonPath("$.data.theme.code").value("SCHOOL_DAY"));
        mockMvc.perform(as(put(admin + "/{id}", id), TEACHER, "*").content(body.replace("\"priority\":5", "\"enabled\":false")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.enabled").value(false));
        mockMvc.perform(get(current).param("date", "2027-06-15")).andExpect(jsonPath("$.data.theme").doesNotExist());
        mockMvc.perform(as(delete(admin + "/{id}", id), TEACHER, "*")).andExpect(status().isOk());
        mockMvc.perform(as(delete(admin + "/{id}", id), TEACHER, "*")).andExpect(status().isNotFound());
    }

    private MockHttpServletRequestBuilder upload(String url, byte[] body, String userId, String permission) {
        MockHttpServletRequestBuilder request = put(url).header("X-Tenant-ID", TENANT).header("X-User-ID", userId)
                .header("X-Roles", "tester").header("X-Permissions", permission).contentType("application/octet-stream").content(body);
        return url.contains("/exams/") ? request.param("title", "Word cơ bản").param("course", "Word 2019").param("app", "word")
                .param("minutes", "50").param("taskCount", "2").param("passScore", "700") : request;
    }

    private static byte[] zip(String text) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("exam.json"));
            zip.write(text.getBytes());
        }
        return bytes.toByteArray();
    }

    private static String sha256(byte[] body) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
    }

    /** The first {@code "id"} of a response body. */
    private static String id(String body) {
        return body.replaceAll("(?s).*?\"id\":\"([^\"]+)\".*", "$1");
    }

    private static String create(String kind, String extra) {
        return """
                {"classIds":["class-practice"],"examId":"exam-word-1","examTitle":"Word cơ bản","app":"word","taskCount":2,
                 "passScore":700,"kind":"%s"%s}
                """.formatted(kind, extra);
    }

    private static String attempt(String clientAttemptId, int score, boolean passed) {
        return """
                {"clientAttemptId":"%s","startedAt":"2027-01-15T08:00:00+07:00","finishedAt":"2027-01-15T08:30:00+07:00",
                 "durationSeconds":1800,"score":%d,"passed":%s,"correctCount":1,"taskCount":2,
                 "tasks":[{"taskId":"p1-t1","projectIndex":0,"taskIndex":0,"skill":"Định dạng đoạn","text":"Căn giữa tiêu đề",
                           "correct":true,"reason":null},
                          {"taskId":"p1-t2","projectIndex":0,"taskIndex":1,"skill":"Phông chữ","text":"Đặt cỡ chữ 14",
                           "correct":false,"reason":"Sai cỡ chữ"}]}
                """.formatted(clientAttemptId, score, passed);
    }

    private void seed() {
        entityManager.createNativeQuery("select set_config('app.tenant_id', :t, true)")
                .setParameter("t", TENANT).getSingleResult();
        EducationUnit school = new EducationUnit();
        school.setId("school-practice"); school.setTenantId(TENANT); school.setName("Practice School"); school.setType("school");
        entityManager.persist(school);
        for (String userId : List.of("usr-practice-a", "usr-practice-b", "usr-practice-other", TEACHER)) {
            User user = new User();
            user.setId(userId); user.setTenantId(TENANT); user.setUsername(userId); user.setEmail(userId + "@example.test");
            user.setFullName(userId.equals(TEACHER) ? "Cô Practice" : userId); user.setStatus("ACTIVE"); user.setMustChangePassword(false);
            user.setIsProfileCompleted(true); user.setRecoveryEmailVerified(false);
            entityManager.persist(user);
        }
        for (String classId : List.of("class-practice", "class-practice-other")) {
            Classroom classroom = new Classroom();
            classroom.setId(classId); classroom.setTenantId(TENANT); classroom.setSchoolId("school-practice");
            classroom.setName(classId.equals("class-practice") ? "Practice 6A" : "Practice 6B"); classroom.setGrade("6");
            classroom.setAcademicYear("2026"); classroom.setStatus("active");
            entityManager.persist(classroom);
        }
        for (String suffix : List.of("a", "b", "other")) {
            Student student = new Student();
            student.setId("stu-practice-" + suffix); student.setTenantId(TENANT); student.setSchoolId("school-practice");
            student.setAcademicClassId(suffix.equals("other") ? "class-practice-other" : "class-practice");
            student.setStudentCode("P-" + suffix); student.setFullName("HS " + suffix);
            student.setAuthUserId("usr-practice-" + suffix); student.setStatus("active");
            entityManager.persist(student);
        }
        entityManager.flush();
    }
}
