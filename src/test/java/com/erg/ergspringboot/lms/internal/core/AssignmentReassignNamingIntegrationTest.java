package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.ReassignPreview;
import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;

/** {@link AssignmentReassignNaming#number} against the real database, one committed create per call (owner rule 10/12/2026). */
@ActiveProfiles("test")
// The media signing key comes from the test profile (application.yml), not a literal here.
@SpringBootTest
@EnabledIf("postgresAvailable")
class AssignmentReassignNamingIntegrationTest {
    private static final String TENANT = "tenant-reassign-naming";
    private static final String QUIZ = "qz_math_g6_base";
    private static final String BASE = "Bài tập 6A";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    static boolean postgresAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private EntityManager entityManager;
    @Autowired private AssignmentReassignNaming naming;
    private TransactionTemplate tx;

    @Autowired
    void transactions(@Qualifier("postgresTransactionManager") PlatformTransactionManager manager) {
        tx = new TransactionTemplate(manager);
    }

    @Test
    void reassignsContinueNumberingAndTheFirstKeepsThePlainName() {
        String classId = seedClass();
        String first = create(classId, 1);
        assertThat(title(first)).isEqualTo(BASE);

        String second = create(classId, 2);
        assertThat(title(second)).isEqualTo(BASE + " (2)");
        assertThat(title(first)).isEqualTo(BASE);

        String third = create(classId, 3);
        assertThat(title(third)).isEqualTo(BASE + " (3)");
        assertThat(title(second)).isEqualTo(BASE + " (2)");
    }

    @Test
    void severalCopiesInOneCreateAreNumberedFromOne() {
        String classId = seedClass();
        List<String> ids = createCopies(classId, 1, 3);

        assertThat(ids.stream().map(this::title).toList()).containsExactly(BASE + " (1)", BASE + " (2)", BASE + " (3)");
        assertThat(title(create(classId, 2))).isEqualTo(BASE + " (4)");
    }

    @Test
    void theTopicLookupRunsAndAnUnknownQuizResolvesNoName() {
        String[] out = {"unset"};
        inTenant(() -> tx.executeWithoutResult(s -> out[0] = naming.base(TENANT, "quiz-missing", null)));
        assertThat(out[0]).isNull();
    }

    @Test
    void anAssignmentTheTeacherRenamedTakesNoNumber() {
        String classId = seedClass();
        String first = create(classId, 1);
        update(first, "Ôn tập chương 1", null);

        String second = create(classId, 2);

        assertThat(title(first)).isEqualTo("Ôn tập chương 1");
        assertThat(title(second)).isEqualTo(BASE);
    }

    @Test
    void archivedOrDraftAssignmentsTakeNoNumberAndAreNotRenamed() {
        String classId = seedClass();
        String archived = create(classId, 1);
        update(archived, null, "archived");
        String draft = create(classId, 2);
        update(draft, null, "draft");

        String visible = create(classId, 3);

        assertThat(title(visible)).isEqualTo(BASE);
        assertThat(title(archived)).isEqualTo(BASE);
        assertThat(title(draft)).isEqualTo(BASE);
    }

    @Test
    void previewMatchesWhatTheNextCreateDoesAndWritesNothing() {
        String classId = seedClass();
        assertThat(preview(classId)).isEqualTo(new ReassignPreview(0, null, null));
        String first = create(classId, 1);

        assertThat(preview(classId)).isEqualTo(new ReassignPreview(1, BASE + " (2)", null));
        assertThat(title(first)).isEqualTo(BASE);

        create(classId, 2);
        String third = create(classId, 3);
        update(third, null, "archived");
        // Two visible (plain, "(2)"), an archived "(3)" no longer counts: the next is (3).
        assertThat(preview(classId)).isEqualTo(new ReassignPreview(2, BASE + " (3)", null));
        assertThat(title(create(classId, 4))).isEqualTo(BASE + " (3)");
    }

    private ReassignPreview preview(String classId) {
        ReassignPreview[] out = new ReassignPreview[1];
        inTenant(() -> tx.executeWithoutResult(s -> out[0] = naming.preview(TENANT, classId, QUIZ, BASE)));
        return out[0];
    }

    private String create(String classId, int order) {
        return createCopies(classId, order, 1).getFirst();
    }

    /** The create path: number the unsaved batch (titled BASE, as a caller that sends a title), then persist it, in one transaction. */
    private List<String> createCopies(String classId, int order, int copies) {
        List<String> ids = new ArrayList<>();
        inTenant(() -> tx.executeWithoutResult(status -> {
            List<Assignment> batch = new ArrayList<>();
            for (int copy = 1; copy <= copies; copy++) {
                Assignment assignment = new Assignment();
                assignment.setId(classId.replace("class-", "asg-") + "-" + order + "-" + copy);
                assignment.setTenantId(TENANT); assignment.setAcademicClassId(classId);
                assignment.setQuizId(QUIZ); assignment.setStatus("active"); assignment.setAssignedBy(classId.replace("class-", "usr-"));
                assignment.setRecipientMode("class"); assignment.setTitle(BASE);
                assignment.setDueAt(OffsetDateTime.now().plusDays(1));
                assignment.setCreatedAt(OffsetDateTime.now().plusSeconds(order).plusNanos(copy * 1000L));
                batch.add(assignment);
                ids.add(assignment.getId());
            }
            naming.number(batch);
            batch.forEach(entityManager::persist);
        }));
        return ids;
    }

    private void update(String id, String title, String status) {
        inTenant(() -> tx.executeWithoutResult(s -> {
            Assignment assignment = entityManager.find(Assignment.class, id);
            if (title != null) assignment.setTitle(title);
            if (status != null) assignment.setStatus(status);
        }));
    }

    private String title(String id) {
        String[] out = new String[1];
        inTenant(() -> tx.executeWithoutResult(s -> out[0] = entityManager.find(Assignment.class, id).getTitle()));
        return out[0];
    }

    private String seedClass() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        inTenant(() -> tx.executeWithoutResult(status -> {
            EducationUnit school = new EducationUnit();
            school.setId("school-" + suffix); school.setTenantId(TENANT); school.setName("Naming " + suffix); school.setType("school");
            entityManager.persist(school);
            User user = new User();
            user.setId("usr-" + suffix); user.setTenantId(TENANT); user.setUsername("usr-" + suffix);
            user.setEmail("usr-" + suffix + "@example.test"); user.setFullName(suffix); user.setStatus("ACTIVE");
            user.setMustChangePassword(false); user.setIsProfileCompleted(true); user.setRecoveryEmailVerified(false);
            entityManager.persist(user);
            Classroom classroom = new Classroom();
            classroom.setId("class-" + suffix); classroom.setTenantId(TENANT); classroom.setSchoolId("school-" + suffix);
            classroom.setName("6A " + suffix); classroom.setGrade("6"); classroom.setAcademicYear("2026"); classroom.setStatus("active");
            entityManager.persist(classroom);
        }));
        return "class-" + suffix;
    }

    private static void inTenant(Runnable work) {
        try (var scope = TenantContext.scope(TenantContext.of(TENANT, "usr-naming", "teacher"))) {
            work.run();
        }
    }
}
