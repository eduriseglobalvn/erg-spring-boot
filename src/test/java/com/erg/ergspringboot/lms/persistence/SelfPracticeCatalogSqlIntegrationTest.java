package com.erg.ergspringboot.lms.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** BUG-035: the Tự ôn catalog is the system-bank curriculum quizzes of the subject and Module the class studies. */
@Testcontainers(disabledWithoutDocker = true)
class SelfPracticeCatalogSqlIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_self_practice")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    private static NamedParameterJdbcTemplate jdbc;
    private static String tenant;
    private static String studiedClass;
    private static String otherClass;

    @BeforeAll
    static void seed() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK).load().migrate();
        jdbc = new NamedParameterJdbcTemplate(dataSource);
        var j = jdbc.getJdbcTemplate();
        Map<String, Object> studied = j.queryForMap("select tenant_id, subject_id, id from curriculum_levels order by id limit 1");
        tenant = (String) studied.get("tenant_id");
        String subject = (String) studied.get("subject_id");
        String level = (String) studied.get("id");
        j.update("insert into curriculum_levels (id, tenant_id, subject_id, code, name, status, sort_order, created_at, updated_at)"
                + " values ('lvl_sp_other', ?, ?, 'SP-OTHER', 'Module khác', 'active', 99, now(), now())", tenant, subject);
        topic("top_sp_a", level);
        topic("top_sp_b", "lvl_sp_other");
        topic("top_sp_hidden", level);
        j.update("update curriculum_topics set self_practice_hidden = true where id = 'top_sp_hidden'");
        studiedClass = j.queryForObject("select id from academic_classes order by id limit 1", String.class);
        otherClass = j.queryForObject("select id from academic_classes order by id offset 1 limit 1", String.class);
        j.update("insert into curriculum_class_subject_allocations (id, tenant_id, school_id, academic_year, academic_class_id, subject_id, level_id)"
                + " values ('alloc_sp', ?, 'sch_sp', '2026-2027', ?, ?, ?)", tenant, studiedClass, subject, level);
        j.update("delete from curriculum_class_subject_allocations where academic_class_id = ?", otherClass);

        quiz("qz_sp_studied", subject, level, "top_sp_a", null, true);
        quiz("qz_sp_other_module", subject, "lvl_sp_other", "top_sp_b", null, true);
        quiz("qz_sp_teacher", subject, level, "top_sp_a", "teacher", true);
        quiz("qz_sp_unpublished", subject, level, "top_sp_a", null, false);
        quiz("qz_sp_no_topic", subject, level, null, null, true);
        // BUG-050: the admin turned this topic off in "Tự ôn".
        quiz("qz_sp_hidden", subject, level, "top_sp_hidden", null, true);
        quiz("qz_sp_in_test", subject, level, "top_sp_a", null, true);
        // BUG-034: a "Bài tập ngoài KCT" package is never self-practice, also in the fallback (both tests assert it is absent).
        quiz("qz_sp_off_kct", subject, level, "top_sp_a", null, true);
        j.update("update lms_quizzes set off_curriculum = true where id = 'qz_sp_off_kct'");
        j.update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, quiz_id, kind)"
                + " values ('asg_sp_test', now(), now(), ?, ?, 'qz_sp_in_test', 'testing')", tenant, otherClass);
        // #278: a test whose window is over no longer hides the quiz; one still running does.
        quiz("qz_sp_test_over", subject, level, "top_sp_a", null, true);
        quiz("qz_sp_test_running", subject, level, "top_sp_a", null, true);
        j.update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, quiz_id, kind, due_at)"
                + " values ('asg_sp_over', now(), now(), ?, ?, 'qz_sp_test_over', 'testing', now() - interval '1 day')", tenant, otherClass);
        j.update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, quiz_id, kind, start_at, max_duration_minutes)"
                + " values ('asg_sp_running', now(), now(), ?, ?, 'qz_sp_test_running', 'testing', now() - interval '5 minutes', 45)", tenant, otherClass);
    }

    @Test
    void aClassWithAModuleSeesOnlyThatModulesPublishedBankQuizzes() {
        assertThat(catalog(studiedClass)).containsExactlyInAnyOrder("qz_sp_studied", "qz_sp_test_over");
    }

    @Test
    void aClassWithoutAllocationsFallsBackToEveryModule() {
        assertThat(catalog(otherClass)).containsExactlyInAnyOrder("qz_sp_studied", "qz_sp_other_module", "qz_sp_test_over");
    }

    @Test
    void aHiddenTopicLeavesTheCatalogButStaysInTheAdminBank() {
        assertThat(catalog(otherClass)).doesNotContain("qz_sp_hidden");
        assertThat(jdbc.queryForList(AssignmentRecipientScope.SELF_PRACTICE_BANK_SQL + " and q.id like 'qz_sp_%'",
                Map.of("tenantId", tenant), String.class)).contains("qz_sp_hidden", "qz_sp_studied", "qz_sp_other_module");
    }

    private static java.util.List<String> catalog(String academicClassId) {
        return jdbc.queryForList(AssignmentRecipientScope.SELF_PRACTICE_QUIZ_IDS_SQL + " and q.id like 'qz_sp_%'",
                Map.of("tenantId", tenant, "academicClassId", academicClassId), String.class);
    }

    private static void topic(String id, String level) {
        jdbc.getJdbcTemplate().update("insert into curriculum_topics (id, tenant_id, level_id, code, name, created_at, updated_at)"
                + " values (?, ?, ?, ?, ?, now(), now())", id, tenant, level, id, id);
    }

    private static void quiz(String id, String subject, String level, String topic, String portal, boolean published) {
        var j = jdbc.getJdbcTemplate();
        j.update("insert into lms_quizzes (id, created_at, updated_at, tenant_id, title, kind, subject_id, level_id, category_id, portal, status)"
                + " values (?, now(), now(), ?, ?, 'train', ?, ?, ?, ?, 'published')", id, tenant, id, subject, level, topic, portal);
        if (published) {
            j.update("insert into quiz_versions (id, created_at, updated_at, quiz_id, tenant_id, version_label, version_number, is_active)"
                    + " values (?, now(), now(), ?, ?, 'v1', 1, true)", "ver_" + id, id, tenant);
        }
    }
}
