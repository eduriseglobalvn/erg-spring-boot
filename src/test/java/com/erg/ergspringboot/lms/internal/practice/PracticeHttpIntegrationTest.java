package com.erg.ergspringboot.lms.internal.practice;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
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

    @Test
    void aTeacherWritesAnExamTriesItAndPublishesItWithoutTheAnswers() throws Exception {
        seed();
        String create = "{\"title\":\"Đề Word 1\",\"app\":\"word\",\"course\":\"Word 2019\",\"minutes\":50,\"passScore\":700}";
        mockMvc.perform(as(post(DRAFTS), "usr-practice-a", STUDENT).content(create)).andExpect(status().isForbidden());
        mockMvc.perform(as(get(DRAFTS), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(post(DRAFTS), TEACHER, AUTHOR).content(create.replace("word", "access"))).andExpect(status().isBadRequest());
        String draft = DRAFTS + "/" + id(mockMvc.perform(as(post(DRAFTS), TEACHER, AUTHOR).content(create)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("draft")).andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.missing", contains("Đề chưa có project nào.")))
                .andExpect(jsonPath("$.data.examId").value(org.hamcrest.Matchers.matchesPattern("mos-[0-9a-f]{32}")))
                .andExpect(jsonPath("$.data.ownerName").value("Cô Practice"))
                .andReturn().getResponse().getContentAsString());

        mockMvc.perform(as(put(draft), TEACHER, AUTHOR).content(saved(1, "Đề Word 1", "")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(2)).andExpect(jsonPath("$.data.contentVersion").value(2))
                .andExpect(jsonPath("$.data.missing", contains("Project 1: chưa có file gốc.", "Project 1: chưa có file đáp án.",
                        "Project 1: nhiệm vụ 1 chưa có đề bài.")));
        mockMvc.perform(as(put(draft), TEACHER, AUTHOR).content(saved(1, "Đề Word 1", "In đậm"))).andExpect(status().isConflict());
        // Only the title differs: the content stays the same version.
        mockMvc.perform(as(put(draft), TEACHER, AUTHOR).content(saved(2, "Đề Word", "")))
                .andExpect(jsonPath("$.data.version").value(3)).andExpect(jsonPath("$.data.contentVersion").value(2));
        mockMvc.perform(as(put(draft), TEACHER, AUTHOR).content(saved(3, "Đề Word", "In đậm"))).andExpect(status().isOk());

        // Files: name, type and bytes are checked.
        byte[] starter = document("starter");
        byte[] answer = document("answer");
        String files = draft + "/projects/p1/files/";
        mockMvc.perform(upload(files + "starter", starter, "usr-practice-a", STUDENT).param("name", "a.docx")).andExpect(status().isForbidden());
        for (String bad : List.of("a.docm", "a.xlsx", "../a.docx", "con.docx", ".docx")) {
            mockMvc.perform(upload(files + "starter", starter, TEACHER, AUTHOR).param("name", bad)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(upload(files + "starter", "no zip".getBytes(), TEACHER, AUTHOR).param("name", "a.docx")).andExpect(status().isBadRequest());
        mockMvc.perform(upload(files + "starter", zip("not Word"), TEACHER, AUTHOR).param("name", "a.docx")).andExpect(status().isBadRequest());
        mockMvc.perform(upload(files + "extra", "MZ".getBytes(), TEACHER, AUTHOR).param("name", "a.exe")).andExpect(status().isBadRequest());
        mockMvc.perform(upload(files + "other", starter, TEACHER, AUTHOR).param("name", "a.docx")).andExpect(status().isBadRequest());
        mockMvc.perform(upload(draft + "/projects/nope/files/starter", starter, TEACHER, AUTHOR).param("name", "a.docx"))
                .andExpect(status().isNotFound());
        mockMvc.perform(upload(files + "starter", starter, TEACHER, AUTHOR).param("name", "Câu lạc bộ.docx")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projects[0].starter.name").value("Câu lạc bộ.docx"))
                .andExpect(jsonPath("$.data.projects[0].starter.size").value(starter.length));
        mockMvc.perform(upload(files + "answer", answer, TEACHER, AUTHOR).param("name", "dap an.docx")).andExpect(status().isOk());
        mockMvc.perform(upload(files + "extra", "old".getBytes(), TEACHER, AUTHOR).param("name", "Robot.glb")).andExpect(status().isOk());
        String withFiles = mockMvc.perform(upload(files + "extra", "new".getBytes(), TEACHER, AUTHOR).param("name", "robot.GLB"))
                .andExpect(jsonPath("$.data.projects[0].extras", hasSize(1))).andExpect(jsonPath("$.data.state").value("untested"))
                .andExpect(jsonPath("$.data.contentVersion").value(7)).andExpect(jsonPath("$.data.version").value(8))
                .andReturn().getResponse().getContentAsString();
        String answerId = withFiles.replaceAll("(?s).*\"answer\":\\{\"id\":\"([^\"]+)\".*", "$1");
        mockMvc.perform(as(get(draft + "/files/" + answerId), TEACHER, AUTHOR)).andExpect(status().isOk()).andExpect(content().bytes(answer));
        mockMvc.perform(as(get(draft + "/files/nope"), TEACHER, AUTHOR)).andExpect(status().isNotFound());

        // Another teacher, and the same user id in another tenant, get what a missing draft gives; an operator sees it.
        String stranger = "usr-practice-stranger";
        mockMvc.perform(as(get(DRAFTS), stranger, AUTHOR)).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        for (MockHttpServletRequestBuilder request : List.of(get(draft), get(draft + "/package"), get(draft + "/files/" + answerId), delete(draft),
                delete(draft + "/files/" + answerId), post(draft + "/publish"), post(draft + "/trial").content(trial(7, true, false)),
                put(draft).content(saved(8, "Của tôi", "x")))) {
            mockMvc.perform(as(request, stranger, AUTHOR)).andExpect(status().isNotFound());
        }
        mockMvc.perform(upload(files + "starter", starter, stranger, AUTHOR).param("name", "a.docx")).andExpect(status().isNotFound());
        mockMvc.perform(get(draft).header("X-Tenant-ID", "tenant-practice-else").header("X-User-ID", TEACHER)
                .header("X-Roles", "tester").header("X-Permissions", AUTHOR)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(draft), stranger, AUTHOR + ",lms.manage")).andExpect(status().isOk());

        // The trial run decides the state, and counts only for the content it ran on.
        Map<String, String> authors = unzip(mockMvc.perform(as(get(draft + "/package"), TEACHER, AUTHOR)).andExpect(status().isOk())
                .andExpect(header().string("X-Content-Version", "7")).andReturn().getResponse().getContentAsByteArray());
        assertThat(authors.keySet()).containsExactly("exam.json", "cau-lac-bo.docx", "p1-dap-an.docx", "p1/robot.GLB");
        assertThat(authors.get("exam.json")).contains("\"answer\":\"p1-dap-an.docx\"").doesNotContain("tested");
        mockMvc.perform(as(post(draft + "/publish"), TEACHER, AUTHOR)).andExpect(status().isConflict());
        mockMvc.perform(as(post(draft + "/trial"), TEACHER, AUTHOR).content(trial(6, true, false))).andExpect(status().isConflict());
        mockMvc.perform(as(post(draft + "/trial"), TEACHER, AUTHOR).content(trial(7, true, false).replace("\"t1\"", "\"t9\"")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(draft + "/trial"), TEACHER, AUTHOR).content(trial(7, true, true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.state").value("failed"));
        mockMvc.perform(as(post(draft + "/publish"), TEACHER, AUTHOR)).andExpect(status().isConflict());
        mockMvc.perform(as(post(draft + "/trial"), TEACHER, AUTHOR).content(trial(7, true, false)))
                .andExpect(jsonPath("$.data.state").value("ready")).andExpect(jsonPath("$.data.contentVersion").value(7))
                .andExpect(jsonPath("$.data.version").value(10)).andExpect(jsonPath("$.data.trial.machine").value("PC-01"))
                .andExpect(jsonPath("$.data.projects[0].suggestions[0].value").value(14));

        mockMvc.perform(as(post(draft + "/publish"), "usr-practice-a", STUDENT)).andExpect(status().isForbidden());
        mockMvc.perform(as(post(draft + "/publish"), TEACHER, AUTHOR)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publishedCurrent").value(true)).andExpect(jsonPath("$.data.publishedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.state").value("ready"));
        String version = version();
        mockMvc.perform(as(post(draft + "/publish"), TEACHER, AUTHOR)).andExpect(status().isOk());
        assertThat(version()).isEqualTo(version);

        // A class gets it: the student's package has no trace of the answer.
        String examId = withFiles.replaceAll("(?s).*?\"examId\":\"([^\"]+)\".*", "$1");
        String assignment = id(mockMvc.perform(as(post(BASE + "/assignments"), TEACHER, "*")
                .content(create("training", "").replace("exam-word-1", examId))).andReturn().getResponse().getContentAsString());
        mockMvc.perform(as(get(DRAFTS), TEACHER, AUTHOR)).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].classNames", contains("Practice 6A"))).andExpect(jsonPath("$.data[0].taskCount").value(1));
        byte[] handedOut = mockMvc.perform(as(get(BASE + "/assignments/{id}/package", assignment), "usr-practice-a", STUDENT))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        Map<String, String> students = unzip(handedOut);
        assertThat(students.keySet()).containsExactly("exam.json", "cau-lac-bo.docx", "p1/robot.GLB");
        assertThat(students.get("exam.json")).doesNotContain("\"answer\"").doesNotContain("tested").doesNotContain("dap-an")
                .contains("\"id\":\"" + examId + "\"", "\"file\":\"cau-lac-bo.docx\"", "\"value\":true", "\"path\":\"\"", "\"value\":null");

        // Changed after publishing: students keep the published one. A new answer drops the suggestions and the trial.
        mockMvc.perform(as(put(draft), TEACHER, AUTHOR).content(saved(12, "Đề Word mới", "In đậm")))
                .andExpect(jsonPath("$.data.publishedCurrent").value(false)).andExpect(jsonPath("$.data.state").value("ready"));
        mockMvc.perform(as(delete(draft + "/files/" + answerId), TEACHER, AUTHOR)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("draft")).andExpect(jsonPath("$.data.trial").doesNotExist())
                .andExpect(jsonPath("$.data.projects[0].suggestions", hasSize(0)));
        mockMvc.perform(as(delete(draft), TEACHER, AUTHOR)).andExpect(status().isOk());
        mockMvc.perform(as(get(draft), TEACHER, AUTHOR)).andExpect(status().isNotFound());
        mockMvc.perform(as(get(BASE + "/assignments/{id}/package", assignment), "usr-practice-a", STUDENT))
                .andExpect(status().isOk()).andExpect(content().bytes(handedOut));
    }

    @Test
    void aDraftRefusesContentTheDesktopAppCannotTake() throws Exception {
        seed();
        String draft = DRAFTS + "/" + id(mockMvc.perform(as(post(DRAFTS), TEACHER, AUTHOR)
                .content("{\"title\":\"Đề\",\"app\":\"word\",\"course\":\"Word\",\"minutes\":50,\"passScore\":700}"))
                .andReturn().getResponse().getContentAsString());
        String good = saved(1, "Đề", "In đậm");
        String project = "{\"id\":\"%s\",\"title\":\"\",\"tasks\":[]}";
        String check = "{\"path\":\"a\",\"value\":1,\"hint\":\"\"}";
        String step = "{\"id\":\"Copy\",\"name\":\"Copy\"}";
        for (String bad : List.of(
                good.replace("\"p1\"", "\"../p1\""), good.replace("\"p1\"", "\"con\""), good.replace("\"minutes\":50", "\"minutes\":0"),
                good.replace("\"Đề\"", "\" \""), good.replace("In đậm", "x".repeat(4001)), good.replace("In đậm", "\\u0000"),
                good.replace("\"value\":true", "\"value\":{\"a\":1}"), good.replace("\"op\":\"ne\"", "\"op\":\"like\""),
                good.replace("\"checks\":[", "\"checks\":[" + (check + ",").repeat(12)),
                good.replace(step, (step + ",").repeat(20) + step),
                projects(java.util.stream.IntStream.range(0, 41).mapToObj(i -> project.formatted("p" + i)).toList()),
                projects(List.of(project.formatted("p1"), project.formatted("P1"))), projects(List.of("null")))) {
            mockMvc.perform(as(put(draft), TEACHER, AUTHOR).content(bad)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(as(put(draft), TEACHER, AUTHOR)
                        .content(projects(java.util.stream.IntStream.range(0, 40).mapToObj(i -> project.formatted("p" + i)).toList())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.projectCount").value(40));
    }

    private static final String DRAFTS = BASE + "/drafts";
    private static final String AUTHOR = "lms.assignment.create";

    private static String projects(List<String> projects) {
        return "{\"version\":1,\"title\":\"Đề\",\"course\":\"Word\",\"minutes\":50,\"passScore\":700,\"projects\":[" + String.join(",", projects) + "]}";
    }

    private static String saved(int version, String title, String text) {
        return """
                {"version":%d,"title":"%s","course":"Word 2019","minutes":50,"passScore":700,"projects":[{"id":"p1","title":"Câu lạc bộ",
                 "tasks":[{"id":"t1","skill":"Định dạng","text":"%s","help":"","checks":[
                   {"path":"Paragraphs(1).Range.Font.Bold","op":"ne","value":true,"hint":"Chưa in đậm."},
                   {"path":"","value":null,"hint":"Chưa dùng ribbon.","steps":[{"id":"Copy","name":"Copy"}],"menu":true}]}]}]}
                """.formatted(version, title, text);
    }

    private static String trial(int contentVersion, boolean answerPasses, boolean starterPasses) {
        return """
                {"contentVersion":%d,"machine":"PC-01","appVersion":"1.0","projects":[{"projectId":"p1",
                 "tasks":[{"taskId":"t1","answerPasses":%s,"starterPasses":%s,"hint":null}],
                 "suggestions":[{"path":"Paragraphs(1).Range.Font.Size","op":null,"value":14,"before":"11","hint":"Chưa có cỡ chữ 14."}]}]}
                """.formatted(contentVersion, answerPasses, starterPasses);
    }

    /** The version of the only exam of the tenant. */
    private String version() throws Exception {
        return mockMvc.perform(as(get(BASE + "/exams"), TEACHER, AUTHOR)).andExpect(jsonPath("$.data", hasSize(1)))
                .andReturn().getResponse().getContentAsString().replaceAll("(?s).*\"version\":\"([0-9a-f]{64})\".*", "$1");
    }

    private static byte[] document(String text) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(text.getBytes());
        }
        return bytes.toByteArray();
    }

    private static Map<String, String> unzip(byte[] body) throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(body))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                entries.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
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
