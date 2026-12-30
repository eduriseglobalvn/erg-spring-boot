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

        assertThat(response.students().items()).hasSize(11); // the 12th is suspended (inactive)
        assertThat(response.assignments().items()).hasSize(5);
        assertThat(response.scoreSummary()).isNotNull();
        assertThat(response.riskSummary()).isNotNull();

        assertThat(statistics.getPrepareStatementCount())
                .as("classWorkspace should use a bounded set of projection/page/aggregate SQL statements")
                // 9th: one aggregate of each student's latest hand-in per assignment (ClassStudentScoreRepository).
                // 10th and 11th: the class's assignment ids, read before each of the two score aggregates.
                .isLessThanOrEqualTo(11);
        assertThat(statistics.getEntityLoadCount())
                .as("projection read should not materialize entity graphs")
                .isZero();
    }

    @Autowired
    private com.erg.ergspringboot.lms.persistence.ClassStudentScoreRepository scores;

    @Test
    void aGroupAssignmentScoreCountsForTheClassOfEachRecipient() {
        String tenantId = "tenant-qc";
        seedClassWorkspace(tenantId, "class-qa", 2, 0); // the last one seeded is inactive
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

    @Test
    void aQuestionSetTopicIsNotACurriculumColumnOfTheScoreSheet() {
        String tenantId = "tenant-qt";
        installTenantGuc(tenantId);
        EducationUnit school = new EducationUnit();
        school.setId("school-qt"); school.setTenantId(tenantId); school.setName("Trường QT"); school.setType("school");
        entityManager.persist(school);
        sql("insert into curriculum_subjects (id, tenant_id, code, name, status, sort_order, created_at, updated_at)"
                + " values ('sub-qt', 'tenant-qt', 'QT', 'Tin', 'active', 1, now(), now())");
        for (String level : new String[] {"lvl-kct", "lvl-bare"}) {
            sql("insert into curriculum_levels (id, tenant_id, subject_id, code, name, status, sort_order, created_at, updated_at)"
                    + " values ('" + level + "', 'tenant-qt', 'sub-qt', '" + level + "', '" + level + "', 'active', 1, now(), now())");
            Classroom classroom = new Classroom();
            classroom.setId("class-" + level); classroom.setTenantId(tenantId); classroom.setSchoolId("school-qt"); classroom.setName(level);
            classroom.setGrade("8"); classroom.setAcademicYear("2026-2027"); classroom.setStatus("active");
            entityManager.persist(classroom);
            entityManager.flush();
            sql("insert into curriculum_class_subject_allocations (id, tenant_id, school_id, academic_year, academic_class_id, subject_id, level_id)"
                    + " values ('al-" + level + "', 'tenant-qt', 'school-qt', '2026-2027', 'class-" + level + "', 'sub-qt', '" + level + "')");
        }
        for (String[] topic : new String[][] {{"t-row", "lvl-kct", "Thuật toán"}, {"t-lesson", "lvl-kct", "Mạng máy tính"},
                {"t-set", "lvl-kct", "GS6 - Part 1"}, {"t-bare", "lvl-bare", "GS6 - Part 2"}}) {
            sql("insert into curriculum_topics (id, tenant_id, level_id, code, name, created_at, updated_at)"
                    + " values ('" + topic[0] + "', 'tenant-qt', '" + topic[1] + "', '" + topic[0] + "', '" + topic[2] + "', now(), now())");
        }
        com.erg.ergspringboot.curriculum.persistence.CurriculumProgram program = new com.erg.ergspringboot.curriculum.persistence.CurriculumProgram();
        program.setId("prog-qt"); program.setTenantId(tenantId); program.setSubjectId("sub-qt"); program.setLevelId("lvl-kct");
        program.setAcademicYear("2026-2027"); program.setName("KCT"); program.setStatus("active");
        entityManager.persist(program);
        com.erg.ergspringboot.curriculum.persistence.CurriculumProgramRow row = new com.erg.ergspringboot.curriculum.persistence.CurriculumProgramRow();
        row.setId("row-qt"); row.setTenantId(tenantId); row.setProgramId("prog-qt"); row.setTopic(" thuật toán "); row.setPeriod(1);
        row.setTitle("Tiết 1"); row.setSortOrder(1); row.setStatus("active");
        entityManager.persist(row);
        sql("insert into content_items (id, tenant_id, content_type, title) values ('item-qt', 'tenant-qt', 'lesson', 'Bài 1')");
        com.erg.ergspringboot.learningcontent.persistence.TopicContentItem lesson = new com.erg.ergspringboot.learningcontent.persistence.TopicContentItem();
        lesson.setId("tci-qt"); lesson.setTenantId(tenantId); lesson.setTopicId("t-lesson"); lesson.setContentItemId("item-qt");
        lesson.setContentRole("lesson"); lesson.setSortOrder(1); lesson.setStatus("active");
        entityManager.persist(lesson);
        entityManager.flush();

        assertThat(boardTopics(tenantId, "class-lvl-kct")).containsExactlyInAnyOrder("t-row", "t-lesson");
        assertThat(boardTopics(tenantId, "class-lvl-bare")).containsExactly("t-bare");
    }

    private java.util.List<String> boardTopics(String tenantId, String classId) {
        return scores.findClassTopics(tenantId, classId, org.springframework.data.domain.PageRequest.of(0, 50)).stream()
                .map(com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardTopicProjection::id).toList();
    }

    private void sql(String statement) {
        entityManager.createNativeQuery(statement).executeUpdate();
    }

    @Autowired
    private com.erg.ergspringboot.lms.persistence.AttemptRepository attempts;

    @Autowired
    private com.erg.ergspringboot.lms.persistence.StudentRepository students;

    @Autowired
    private com.erg.ergspringboot.lms.persistence.ClassRosterRepository rosters;

    /** #641: one statement for the students of several classes, with the same rows as each class's own workspace. */
    @Test
    void classRostersReadsSeveralClassesInOneStatementAndMatchesTheWorkspace() {
        String tenantId = "tenant-qc";
        seedClassWorkspace(tenantId, "class-ra", 62, 3); // the last one is inactive
        Classroom classB = new Classroom();
        classB.setId("class-rb"); classB.setTenantId(tenantId); classB.setSchoolId("school-qc"); classB.setName("Roster 10A2");
        classB.setGrade("10"); classB.setAcademicYear("2026"); classB.setStatus("active");
        entityManager.persist(classB);
        for (int index = 1; index <= 2; index++) {
            Student student = new Student();
            student.setId("student-rb-" + index); student.setTenantId(tenantId); student.setSchoolId("school-qc");
            student.setAcademicClassId("class-rb"); student.setStudentCode("SRB" + index); student.setFullName("Student B" + index);
            student.setUsername("studentrb" + index); student.setStatus("active"); student.setPreview(index == 2);
            entityManager.persist(student);
        }
        entityManager.flush();
        entityManager.clear();
        installTenantGuc(tenantId);
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        java.util.List<com.erg.ergspringboot.lms.persistence.projection.StudentRosterProjection> plain =
                rosters.findRosters(tenantId, java.util.List.of("class-ra", "class-rb"), false);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        assertThat(plain).filteredOn(row -> "class-ra".equals(row.academicClassId())).hasSize(61);
        assertThat(plain).filteredOn(row -> "class-rb".equals(row.academicClassId())).hasSize(1); // not the test student
        assertThat(plain).allMatch(row -> row.currentAttemptStatus() == null);

        java.util.List<com.erg.ergspringboot.lms.persistence.projection.StudentRosterProjection> progress =
                rosters.findRosters(tenantId, java.util.List.of("class-ra"), true);
        ClassWorkspaceResponse workspace = service.classWorkspace(tenantId, "class-ra", "school-qc", "active", 0, 200, null, 0, 5, true, true);
        assertThat(workspace.students().items()).hasSize(61); // was cut at 50
        assertThat(progress).extracting(row -> row.id() + row.currentAssignmentTitle() + row.currentAttemptStatus())
                .containsExactlyElementsOf(workspace.students().items().stream()
                        .map(row -> row.id() + row.currentAssignmentTitle() + row.currentAttemptStatus()).toList());
        assertThat(progress).anyMatch(row -> row.currentAttemptStatus() != null);
    }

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
