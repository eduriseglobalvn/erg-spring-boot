package com.erg.ergspringboot.lcms.persistence.quiz.bank;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

/** The bank lists and the assign/copy check read {@code shared_at} in SQL, so the visibility rules are proven against Postgres. */
@ActiveProfiles("test")
@SpringBootTest
@Transactional
@EnabledIf("postgresAvailable")
class TeacherQuizSharingPersistenceTest {
    private static final String TENANT = "tenant-quiz-sharing";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired private QuizRepository quizzes;
    @Autowired private QuizVersionRepository versions;
    @Autowired private JdbcTemplate jdbc;

    private String owner;
    private String otherTeacher;
    private Quiz quiz;

    @BeforeEach
    void ownersQuiz() {
        List<String> users = jdbc.queryForList("select id from users order by id limit 2", String.class);
        assertThat(users).hasSize(2);
        owner = users.get(0);
        otherTeacher = users.get(1);
        Quiz created = new Quiz();
        created.setTenantId(TENANT);
        created.setPortal("teacher");
        created.setTitle("Bài của giáo viên");
        created.setKind("train");
        created.setStatus("published");
        created.setOwnerUserId(owner);
        quiz = quizzes.saveAndFlush(created);
    }

    @Test
    void theOwnerSeesTheirPrivateQuizAndAnotherTeacherDoesNot() {
        assertThat(visibleTo(owner)).contains(quiz.getId());
        assertThat(visibleTo(otherTeacher)).doesNotContain(quiz.getId());
        assertThat(notAssignableBy(otherTeacher)).isEqualTo(1);
        assertThat(notAssignableBy(owner)).isZero();
    }

    @Test
    void anotherTeacherSeesAndMayAssignASharedQuiz() {
        share(OffsetDateTime.now());

        assertThat(visibleTo(otherTeacher)).contains(quiz.getId());
        QuestionBankQuizOptionProjection row = quizzes.findQuestionBankQuizOptionsWithoutStatusAndSearch(
                TENANT, null, null, null, null, otherTeacher, PageRequest.of(0, 50)).getFirst();
        assertThat(row.sharedAt()).isNotNull();
        assertThat(row.ownerUserId()).isEqualTo(owner);
        assertThat(notAssignableBy(otherTeacher)).isZero();
    }

    @Test
    void unsharingHidesTheQuizAgainWithoutRetiringIt() {
        share(OffsetDateTime.now());
        share(null);

        assertThat(visibleTo(otherTeacher)).doesNotContain(quiz.getId());
        assertThat(notAssignableBy(otherTeacher)).isEqualTo(1);
        // work already assigned plays this quiz's pinned version, so the row stays live and published
        Quiz reloaded = quizzes.findById(quiz.getId()).orElseThrow();
        assertThat(reloaded.getDeletedAt()).isNull();
        assertThat(reloaded.getStatus()).isEqualTo("published");
    }

    private void share(OffsetDateTime at) {
        quiz.setSharedAt(at);
        quiz = quizzes.saveAndFlush(quiz);
    }

    private List<String> visibleTo(String viewer) {
        return quizzes.findQuestionBankQuizOptionsWithoutStatusAndSearch(TENANT, null, null, null, null, viewer, PageRequest.of(0, 50))
                .stream().map(QuestionBankQuizOptionProjection::id).toList();
    }

    private long notAssignableBy(String teacher) {
        return versions.countTeacherQuizzesNotOwnedBy(TENANT, List.of(quiz.getId()), teacher);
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
