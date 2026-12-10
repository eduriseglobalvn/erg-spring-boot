package com.erg.ergspringboot.lcms.persistence.quiz.bank;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AssignmentRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;

/**
 * BUG-034 "Bài tập ngoài KCT": the training office's package is listed for every teacher with its marker, and once assigned as
 * training it still never becomes student self-practice. Both reads are SQL, so they are proven against Postgres.
 */
@ActiveProfiles("test")
@SpringBootTest
@EnabledIf("postgresAvailable")
class OffCurriculumQuizPersistenceTest {
    private static final String TENANT = "tenant-off-kct";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired private EntityManager entityManager;
    @Autowired private QuizRepository quizzes;
    @Autowired private AssignmentRepository assignments;
    private TransactionTemplate tx;

    @Autowired
    void transactions(@Qualifier("postgresTransactionManager") PlatformTransactionManager manager) {
        tx = new TransactionTemplate(manager);
    }

    @Test
    void everyTeacherSeesTheOffCurriculumPackageWithItsMarker() {
        String suffix = suffix();
        String admin = seedUser("pdt-" + suffix);
        String quizId = seedQuiz("ic3-" + suffix, admin, true);

        List<QuestionBankQuizOptionProjection> rows = inTenant(() -> quizzes.findQuestionBankQuizOptionsWithoutStatusAndSearch(
                TENANT, null, null, null, null, "teacher-" + suffix, PageRequest.of(0, 50)));

        QuestionBankQuizOptionProjection row = rows.stream().filter(r -> r.id().equals(quizId)).findFirst().orElseThrow();
        assertThat(row.offCurriculum()).isTrue();
        assertThat(row.collectionLabel()).isEqualTo("IC3");
        assertThat(row.subjectId()).isNull();
    }

    @Test
    void anAssignedOffCurriculumPackageIsNotSelfPractice() {
        String suffix = suffix();
        String admin = seedUser("pdt-" + suffix);
        String classId = seedClass(suffix);
        String offKct = seedQuiz("ic3-" + suffix, admin, true);
        String kct = seedQuiz("kct-" + suffix, admin, false);
        assign(classId, offKct);
        assign(classId, kct);

        List<String> practice = inTenant(() -> assignments.findSelfPracticeQuizIds(TENANT, null, classId, null));

        assertThat(practice).contains(kct).doesNotContain(offKct);
    }

    private String seedQuiz(String id, String owner, boolean offCurriculum) {
        inTenant(() -> tx.execute(s -> {
            Quiz quiz = new Quiz();
            quiz.setId(id); quiz.setTenantId(TENANT); quiz.setPortal("lcms"); quiz.setTitle("Đề " + id);
            quiz.setKind("train"); quiz.setStatus("published"); quiz.setOwnerUserId(owner);
            quiz.setOffCurriculum(offCurriculum); quiz.setCollectionLabel(offCurriculum ? "IC3" : null);
            entityManager.persist(quiz);
            return id;
        }));
        return id;
    }

    private void assign(String classId, String quizId) {
        inTenant(() -> tx.execute(s -> {
            Assignment assignment = new Assignment();
            assignment.setId("asg-" + quizId); assignment.setTenantId(TENANT); assignment.setAcademicClassId(classId);
            assignment.setQuizId(quizId); assignment.setStatus("active"); assignment.setKind(Assignment.KIND_TRAINING);
            assignment.setRecipientMode("class"); assignment.setTitle("Bài " + quizId);
            assignment.setDueAt(OffsetDateTime.now().plusDays(1));
            entityManager.persist(assignment);
            return quizId;
        }));
    }

    private String seedUser(String id) {
        inTenant(() -> tx.execute(s -> {
            User user = new User();
            user.setId(id); user.setTenantId(TENANT); user.setUsername(id);
            user.setEmail(id + "@example.test"); user.setFullName("Phòng đào tạo"); user.setStatus("ACTIVE");
            user.setMustChangePassword(false); user.setIsProfileCompleted(true); user.setRecoveryEmailVerified(false);
            entityManager.persist(user);
            return id;
        }));
        return id;
    }

    private String seedClass(String suffix) {
        inTenant(() -> tx.execute(s -> {
            EducationUnit school = new EducationUnit();
            school.setId("school-" + suffix); school.setTenantId(TENANT); school.setName("Off KCT " + suffix); school.setType("school");
            entityManager.persist(school);
            Classroom classroom = new Classroom();
            classroom.setId("class-" + suffix); classroom.setTenantId(TENANT); classroom.setSchoolId("school-" + suffix);
            classroom.setName("6A " + suffix); classroom.setGrade("6"); classroom.setAcademicYear("2026"); classroom.setStatus("active");
            entityManager.persist(classroom);
            return suffix;
        }));
        return "class-" + suffix;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static <T> T inTenant(Supplier<T> work) {
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, "usr-off-kct", "teacher"))) {
            return work.get();
        }
    }

    static boolean postgresAvailable() {
        String url = System.getProperty("erg.test.postgres.url", System.getenv("ERG_TEST_POSTGRES_URL"));
        if (url != null && !url.isBlank()) return true;
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
