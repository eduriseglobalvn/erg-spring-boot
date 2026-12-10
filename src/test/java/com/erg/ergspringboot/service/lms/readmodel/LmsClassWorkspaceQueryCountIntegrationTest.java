package com.erg.ergspringboot.service.lms.readmodel;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.common.response.lms.LmsClassWorkspaceResponses.ClassWorkspaceResponse;
import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.OffsetDateTime;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

@ActiveProfiles("test")
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Transactional
@EnabledIf("postgresProofDatabaseAvailable")
class LmsClassWorkspaceQueryCountIntegrationTest {

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    static boolean postgresProofDatabaseAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired
    private com.erg.ergspringboot.lms.LmsReadModelPort service;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    @Qualifier("postgresEntityManagerFactory")
    private EntityManagerFactory entityManagerFactory;

    @Test
    void classWorkspaceReadModelKeepsQueryCountBoundedAcrossNestedRows() {
        seedClassWorkspace("tenant-qc", "class-qc", 12, 5);
        entityManager.flush();
        entityManager.clear();
        installTenantGuc("tenant-qc");

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        ClassWorkspaceResponse response = service.classWorkspace(
                "tenant-qc",
                "class-qc",
                "school-qc",
                null,
                0,
                12,
                null,
                0,
                5,
                true,
                true
        );

        assertThat(response.students().items()).hasSize(12);
        assertThat(response.assignments().items()).hasSize(5);
        assertThat(response.scoreSummary()).isNotNull();
        assertThat(response.riskSummary()).isNotNull();

        assertThat(statistics.getPrepareStatementCount())
                .as("classWorkspace should use a bounded set of projection/page/aggregate SQL statements")
                // 9th: one aggregate of each student's latest hand-in per assignment (ClassStudentScoreRepository).
                .isLessThanOrEqualTo(9);
        assertThat(statistics.getEntityLoadCount())
                .as("projection read should not materialize entity graphs")
                .isZero();
    }

    @Autowired
    private com.erg.ergspringboot.lms.persistence.ClassStudentScoreRepository scores;

    @Test
    void aGroupAssignmentScoreCountsForTheClassOfEachRecipient() {
        String tenantId = "tenant-qc";
        seedClassWorkspace(tenantId, "class-qa", 1, 0);
        Classroom classB = new Classroom();
        classB.setId("class-qb"); classB.setTenantId(tenantId); classB.setSchoolId("school-qc"); classB.setName("Query Count 10A2");
        classB.setGrade("10"); classB.setAcademicYear("2026"); classB.setStatus("active");
        entityManager.persist(classB);
        Student studentB = new Student();
        studentB.setId("student-qb-1"); studentB.setTenantId(tenantId); studentB.setSchoolId("school-qc");
        studentB.setAcademicClassId("class-qb"); studentB.setStudentCode("SQB1"); studentB.setFullName("Student B1");
        studentB.setUsername("studentqb1"); studentB.setEmail("studentqb1@example.test"); studentB.setStatus("active");
        entityManager.persist(studentB);
        Assignment group = new Assignment();
        group.setId("assignment-group"); group.setTenantId(tenantId); group.setAcademicClassId("class-qa");
        group.setQuizId("qz_math_g6_base"); group.setSubjectId("sub_math"); group.setStatus("active");
        group.setAssignedBy("teacher-qc"); group.setRecipientMode("group"); group.setTitle("Nhóm HSG");
        entityManager.persist(group);
        for (String[] row : new String[][] {{"student-qc-1", "class-qa"}, {"student-qb-1", "class-qb"}}) {
            com.erg.ergspringboot.lms.persistence.AssignmentRecipient recipient = new com.erg.ergspringboot.lms.persistence.AssignmentRecipient();
            recipient.setTenantId(tenantId); recipient.setAssignmentId("assignment-group"); recipient.setStudentId(row[0]);
            recipient.setClassId(row[1]); recipient.setSourceMode("group");
            entityManager.persist(recipient);
            Attempt attempt = new Attempt();
            attempt.setId("attempt-group-" + row[0]); attempt.setTenantId(tenantId); attempt.setAssignmentId("assignment-group");
            attempt.setQuizId("qz_math_g6_base"); attempt.setStudentId(row[0]); attempt.setStatus("submitted");
            attempt.setClassId(row[1]); // what LmsAttemptUseCase.attemptClass stamps for group homework
            attempt.setPercent(80.0D); attempt.setScore(8.0D); attempt.setMaxScore(10.0D); attempt.setPassed(true);
            attempt.setStartedAt(OffsetDateTime.now().minusHours(1)); attempt.setSubmittedAt(OffsetDateTime.now());
            attempt.setUpdatedAt(OffsetDateTime.now());
            entityManager.persist(attempt);
        }
        entityManager.flush();
        entityManager.clear();
        installTenantGuc(tenantId);
        java.util.List<String> completed = com.erg.ergspringboot.lms.LmsStatePolicy.completedAttemptStates();

        assertThat(scores.findClassAttempts(tenantId, "class-qb", completed, org.springframework.data.domain.PageRequest.of(0, 50)))
                .extracting(com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardAttemptProjection::studentId)
                .containsExactly("student-qb-1");
        assertThat(scores.findClassAttempts(tenantId, "class-qa", completed, org.springframework.data.domain.PageRequest.of(0, 50)))
                .extracting(com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardAttemptProjection::studentId)
                .containsExactly("student-qc-1");
        assertThat(scores.summarizeClassStudentScores(tenantId, "class-qb", java.util.List.of("student-qb-1", "student-qc-1")))
                .extracting(com.erg.ergspringboot.lms.persistence.projection.ClassStudentScoreProjection::studentId)
                .containsExactly("student-qb-1");
        assertThat(attempts.summarizeClassWorkspaceScores(tenantId, "class-qb").attemptedStudentCount()).isEqualTo(1L);
        assertThat(students.findClassRoster(tenantId, "class-qb", null, org.springframework.data.domain.PageRequest.of(0, 50)).getContent())
                .extracting(com.erg.ergspringboot.lms.persistence.projection.StudentRosterProjection::currentAssignmentTitle)
                .containsExactly("Nhóm HSG");
    }

    @Autowired
    private com.erg.ergspringboot.lms.persistence.AttemptRepository attempts;

    @Autowired
    private com.erg.ergspringboot.lms.persistence.StudentRepository students;

    private void seedClassWorkspace(String tenantId, String classId, int studentCount, int assignmentCount) {
        OffsetDateTime now = OffsetDateTime.now();
        EducationUnit school = new EducationUnit();
        school.setId("school-qc"); school.setTenantId(tenantId); school.setName("Query Count School"); school.setType("school");
        entityManager.persist(school);
        User teacher = new User();
        teacher.setId("teacher-qc"); teacher.setTenantId(tenantId); teacher.setUsername("teacher-qc");
        teacher.setEmail("teacher-qc@example.test"); teacher.setFullName("Query Count Teacher"); teacher.setStatus("ACTIVE");
        teacher.setMustChangePassword(false); teacher.setIsProfileCompleted(true); teacher.setRecoveryEmailVerified(false);
        entityManager.persist(teacher);
        Classroom classroom = new Classroom();
        classroom.setId(classId);
        classroom.setTenantId(tenantId);
        classroom.setSchoolId("school-qc");
        classroom.setName("Query Count 10A1");
        classroom.setGrade("10");
        classroom.setAcademicYear("2026");
        classroom.setStatus("active");
        classroom.setHomeroomTeacherId("teacher-qc");
        entityManager.persist(classroom);

        for (int index = 1; index <= studentCount; index++) {
            Student student = new Student();
            student.setId("student-qc-" + index);
            student.setTenantId(tenantId);
            student.setSchoolId("school-qc");
            student.setAcademicClassId(classId);
            student.setStudentCode("SQC" + index);
            student.setFullName("Student " + index);
            student.setUsername("student" + index);
            student.setEmail("student" + index + "@example.test");
            student.setStatus(index == studentCount ? "inactive" : "active");
            entityManager.persist(student);
        }

        for (int index = 1; index <= assignmentCount; index++) {
            Assignment assignment = new Assignment();
            assignment.setId("assignment-qc-" + index);
            assignment.setTenantId(tenantId);
            assignment.setAcademicClassId(classId);
            assignment.setQuizId("qz_math_g6_base");
            assignment.setSubjectId("sub_math");
            assignment.setDueAt(index <= 2 ? now.minusDays(index) : now.plusDays(index));
            assignment.setStatus("active");
            assignment.setAssignedBy("teacher-qc");
            assignment.setRecipientMode("CLASS");
            entityManager.persist(assignment);
        }

        for (int student = 1; student <= studentCount; student++) {
            for (int assignment = 1; assignment <= assignmentCount; assignment++) {
                if (assignment <= 2 && student % 3 == 0) {
                    continue;
                }
                Attempt attempt = new Attempt();
                attempt.setId("attempt-qc-" + student + "-" + assignment);
                attempt.setTenantId(tenantId);
                attempt.setAssignmentId("assignment-qc-" + assignment);
                attempt.setQuizId("qz_math_g6_base");
                attempt.setStudentId("student-qc-" + student);
                attempt.setStatus("submitted");
                attempt.setPercent(student % 4 == 0 ? 42.0D : 86.0D);
                attempt.setScore(student % 4 == 0 ? 42.0D : 86.0D);
                attempt.setMaxScore(100.0D);
                attempt.setPassed(student % 4 != 0);
                attempt.setStartedAt(now.minusHours(assignment + 1L));
                attempt.setSubmittedAt(now.minusHours(assignment));
                attempt.setUpdatedAt(now.minusHours(assignment));
                entityManager.persist(attempt);
            }
        }
    }

    private void installTenantGuc(String tenantId) {
        entityManager.createNativeQuery("select set_config('app.tenant_id', :tenantId, true)")
                .setParameter("tenantId", tenantId)
                .getSingleResult();
    }
}
