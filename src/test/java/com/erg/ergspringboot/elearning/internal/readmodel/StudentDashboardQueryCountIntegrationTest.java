package com.erg.ergspringboot.elearning.internal.readmodel;

import com.erg.ergspringboot.elearning.api.StudentDashboardReadScope;
import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.common.response.elearning.StudentDashboardResponses.StudentDashboardResponse;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.OffsetDateTime;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Transactional
class StudentDashboardQueryCountIntegrationTest {

    @Autowired
    private StudentDashboardReadService service;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    @Qualifier("postgresEntityManagerFactory")
    private EntityManagerFactory entityManagerFactory;

    @Test
    void studentDashboardReadModelKeepsQueryCountBoundedAcrossAssignmentsAndAttempts() {
        seedStudentDashboard("tenant-sdq", "student-user-sdq", "student-row-sdq", "class-sdq", 12);
        entityManager.flush();
        entityManager.clear();

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        StudentDashboardResponse response = service.studentDashboard(readScope("student-user-sdq", "tenant-sdq"));

        assertThat(response.profile().studentId()).isEqualTo("student-row-sdq");
        assertThat(response.assignments()).hasSize(12);
        assertThat(response.nextActions()).hasSizeLessThanOrEqualTo(5);
        assertThat(response.summary().activeAssignmentCount()).isEqualTo(12);
        assertThat(response.summary().scoreSummary()).isNotNull();
        assertThat(response.announcements())
                .as("Announcement persistence is not wired yet; dashboard must not invent or leak target data.")
                .isEmpty();

        assertThat(statistics.getPrepareStatementCount())
                .as("studentDashboard should use a bounded set of profile, projection and aggregate SQL statements")
                // 7th: one-row lookup of the class leaderboard switch (V138), so the student menu can hide "Xếp hạng".
                .isLessThanOrEqualTo(7);
        assertThat(statistics.getEntityLoadCount())
                .as("studentDashboard may load only the profile User and Student entities, not assignment/attempt graphs")
                .isLessThanOrEqualTo(2);
    }

    @Test
    void correctCountIsReadFromTheAttemptTheScoreComesFrom() {
        seedStudentDashboard("tenant-best", "student-user-best", "student-row-best", "class-best", 1);
        Attempt best = new Attempt();
        best.setId("attempt-sdq-best");
        best.setTenantId("tenant-best");
        best.setAssignmentId("assignment-sdq-1");
        best.setQuizId("qz_math_g6_base");
        best.setStudentId("student-row-best");
        best.setStatus("submitted");
        best.setPercent(100.0D);
        best.setScore(100.0D);
        best.setMaxScore(100.0D);
        best.setPassed(true);
        // Handed in before the 88% attempt of the seed.
        best.setStartedAt(OffsetDateTime.now().minusHours(6));
        best.setSubmittedAt(OffsetDateTime.now().minusHours(5));
        best.setUpdatedAt(OffsetDateTime.now().minusHours(5));
        entityManager.persist(best);
        entityManager.flush();
        sql("insert into quiz_versions (id, created_at, updated_at, quiz_id, tenant_id, version_label, version_number) "
                + "values ('qv-sdq', now(), now(), 'qz_math_g6_base', 'tenant-best', 'sdq', 9001)");
        for (String id : List.of("vq-1", "vq-2")) {
            sql("insert into quiz_version_questions (id, created_at, updated_at, quiz_version_id, tenant_id, runtime_question_id, kind, order_index, "
                    + "body, answer_key) values (?1, now(), now(), 'qv-sdq', 'tenant-best', ?1, 'single_choice', 0, cast('{}' as jsonb), cast('{}' as jsonb))", id);
        }
        answer("attempt-sdq-best", "vq-1", true);
        answer("attempt-sdq-best", "vq-2", true);
        answer("attempt-sdq-1", "vq-1", true);
        answer("attempt-sdq-1", "vq-2", false);
        entityManager.clear();

        var assignment = service.studentDashboard(readScope("student-user-best", "tenant-best")).assignments().getFirst();

        assertThat(assignment.correctCount()).isEqualTo(2);
    }

    @Test
    void firstPageHoldsTheWorkStillOwedThenTheLatestOfTheRest() {
        seedStudentDashboard("tenant-page", "student-user-page", "student-row-page", "class-page", 0);
        OffsetDateTime now = OffsetDateTime.now();
        // 55 old ones, day 1 the most recent: odd days handed in, even days missed.
        for (int day = 1; day <= 55; day++) {
            pageAssignment("old-" + day, now.minusDays(day));
            if (day % 2 == 1) pageHandIn("old-" + day, now.minusDays(day).minusHours(1));
        }
        pageAssignment("no-due", null);
        pageAssignment("next-week", now.plusDays(7));
        pageAssignment("due-soon", now.plusHours(1));
        pageAssignment("done-early", now.plusDays(9));
        pageHandIn("done-early", now.minusMinutes(5));
        entityManager.flush();
        entityManager.clear();

        StudentDashboardResponse page = service.studentDashboard(readScope("student-user-page", "tenant-page"));

        assertThat(page.assignmentsHasMore()).isTrue();
        assertThat(page.assignments()).hasSize(50).extracting("id")
                .startsWith("due-soon", "next-week", "no-due", "done-early", "old-1", "old-2", "old-3")
                .doesNotContain("old-55");
        assertThat(page.nextActions().getFirst().targetId()).isEqualTo("due-soon");
    }

    private void pageAssignment(String id, OffsetDateTime dueAt) {
        Assignment assignment = new Assignment();
        assignment.setId(id);
        assignment.setTenantId("tenant-page");
        assignment.setAcademicClassId("class-page");
        assignment.setQuizId("qz_math_g6_base");
        assignment.setSubjectId("sub_math");
        assignment.setDueAt(dueAt);
        assignment.setStatus("active");
        assignment.setAssignedBy("student-user-page");
        assignment.setRecipientMode("CLASS");
        entityManager.persist(assignment);
    }

    private void pageHandIn(String assignmentId, OffsetDateTime at) {
        Attempt attempt = new Attempt();
        attempt.setId("attempt-" + assignmentId);
        attempt.setTenantId("tenant-page");
        attempt.setAssignmentId(assignmentId);
        attempt.setQuizId("qz_math_g6_base");
        attempt.setStudentId("student-row-page");
        attempt.setStatus("submitted");
        attempt.setPercent(80.0D);
        attempt.setStartedAt(at);
        attempt.setSubmittedAt(at);
        attempt.setUpdatedAt(at);
        entityManager.persist(attempt);
    }

    private void answer(String attemptId, String questionId, boolean correct) {
        sql("insert into attempt_answers (attempt_id, quiz_version_question_id, tenant_id, correct) values (?1, ?2, 'tenant-best', ?3)",
                attemptId, questionId, correct);
    }

    private void sql(String statement, Object... values) {
        var query = entityManager.createNativeQuery(statement);
        for (int i = 0; i < values.length; i++) query.setParameter(i + 1, values[i]);
        query.executeUpdate();
    }

    private static StudentDashboardReadScope readScope(String userId, String tenantId) {
        return new StudentDashboardReadScope(
                userId,
                tenantId,
                null,
                null,
                List.of("student"),
                List.of("elearning.assignment.read_self", "student.workspace.access"),
                List.of(),
                List.of("elearning"),
                "student",
                "self"
        );
    }

    private void seedStudentDashboard(
            String tenantId,
            String userId,
            String studentId,
            String classId,
            int assignmentCount
    ) {
        OffsetDateTime now = OffsetDateTime.now();
        EducationUnit school = new EducationUnit();
        school.setId("school-sdq"); school.setTenantId(tenantId); school.setName("Student Dashboard School"); school.setType("school");
        entityManager.persist(school);

        User user = new User();
        user.setId(userId);
        user.setTenantId(tenantId);
        user.setEmail("student-sdq@example.test");
        user.setFullName("Student Dashboard Query Count");
        user.setStatus("active");
        user.setAccountType("student");
        user.setMustChangePassword(false);
        user.setIsProfileCompleted(true);
        user.setRecoveryEmailVerified(false);
        entityManager.persist(user);

        Classroom classroom = new Classroom();
        classroom.setId(classId);
        classroom.setTenantId(tenantId);
        classroom.setSchoolId("school-sdq");
        classroom.setName("Student Dashboard 10A1");
        classroom.setGrade("10");
        classroom.setAcademicYear("2026");
        classroom.setStatus("active");
        classroom.setHomeroomTeacherId(userId);
        entityManager.persist(classroom);

        Student student = new Student();
        student.setId(studentId);
        student.setTenantId(tenantId);
        student.setSchoolId("school-sdq");
        student.setAcademicClassId(classId);
        student.setStudentCode("SDQ001");
        student.setFullName("Student Dashboard Query Count");
        student.setUsername("student-sdq");
        student.setAuthUserId(userId);
        student.setEmail("student-sdq@example.test");
        student.setStatus("active");
        entityManager.persist(student);

        for (int index = 1; index <= assignmentCount; index++) {
            Assignment assignment = new Assignment();
            assignment.setId("assignment-sdq-" + index);
            assignment.setTenantId(tenantId);
            assignment.setAcademicClassId(classId);
            assignment.setQuizId("qz_math_g6_base");
            assignment.setSubjectId("sub_math");
            assignment.setDueAt(now.plusDays(index));
            assignment.setStatus("active");
            assignment.setAssignedBy(userId);
            assignment.setRecipientMode("CLASS");
            entityManager.persist(assignment);

            if (index % 3 != 0) {
                Attempt attempt = new Attempt();
                attempt.setId("attempt-sdq-" + index);
                attempt.setTenantId(tenantId);
                attempt.setAssignmentId(assignment.getId());
                attempt.setQuizId(assignment.getQuizId());
                attempt.setStudentId(studentId);
                attempt.setStatus(index % 4 == 0 ? "in_progress" : "submitted");
                attempt.setPercent(index % 4 == 0 ? 35.0D : 88.0D);
                attempt.setScore(index % 4 == 0 ? 35.0D : 88.0D);
                attempt.setMaxScore(100.0D);
                attempt.setPassed(index % 4 != 0);
                attempt.setStartedAt(now.minusHours(index + 1L));
                attempt.setSubmittedAt(index % 4 == 0 ? null : now.minusHours(index));
                attempt.setUpdatedAt(now.minusHours(index));
                entityManager.persist(attempt);
            }
        }
    }
}
