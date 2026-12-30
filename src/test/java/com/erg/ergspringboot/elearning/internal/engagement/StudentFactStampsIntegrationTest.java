package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentWalletResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PET and wallet reads scan the season only when the student has something new (erg-system#639), and what they write is the same
 * whichever read or job comes first. Commits real rows: a stamp counts only after its transaction commits.
 */
@ActiveProfiles("test")
@SpringBootTest
class StudentFactStampsIntegrationTest {

    private static final String TENANT = "tenant-stamps";
    private static final List<String> TABLES = List.of("student_wallet_ledger", "student_wallet", "student_pet_ledger", "student_pet_egg",
            "student_pet", "student_frame", "student_rank_lp_change", "student_rank", "attempt_answers", "lms_attempts", "lms_assignments",
            "quiz_version_questions", "quiz_versions", "lms_quizzes", "lms_students", "academic_classes", "education_units", "users");

    /** Noon of the real day: the reads use the real "now" for the season, and no test runs across a day. */
    @TestConfiguration
    static class Noon {
        @Bean
        @Primary
        Clock stampsTestClock() {
            LocalDateTime noon = java.time.LocalDate.now(LeaderboardXp.ZONE).atTime(12, 0);
            return Clock.fixed(noon.atZone(LeaderboardXp.ZONE).toInstant(), LeaderboardXp.ZONE);
        }
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private StudentPetService pets;
    @Autowired private StudentWalletService wallets;
    @Autowired private StudentRankService ranks;

    @BeforeEach
    void seed() {
        clean();
        write("""
                insert into users (id, created_at, updated_at, tenant_id, email, full_name, status, account_type, must_change_password,
                    is_profile_completed, recovery_email_verified)
                select 'usr-st-' || n, now(), now(), 'tenant-stamps', 'st' || n || '@example.test', 'st' || n, 'active', 'student', false, true, false
                from generate_series(0, 2) n
                """);
        write("""
                insert into education_units (id, created_at, updated_at, tenant_id, name, type) values ('school-st', now(), now(), 'tenant-stamps', 'S', 'school')
                """);
        write("""
                insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, grade, academic_year, status, homeroom_teacher_id)
                values ('class-st', now(), now(), 'tenant-stamps', 'school-st', '6A', '6', '2026', 'active', 'usr-st-0')
                """);
        write("""
                insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, student_code, full_name, username, auth_user_id, status)
                select 's-st-' || n, now(), now(), 'tenant-stamps', 'school-st', 'class-st', 'ST' || n, 'st' || n, 'st' || n, 'usr-st-' || n, 'active'
                from generate_series(1, 2) n
                """);
        write("""
                insert into lms_quizzes (id, created_at, updated_at, tenant_id, title, kind, settings, status)
                values ('qz-st', now(), now(), 'tenant-stamps', 'Q', 'practice', cast('{}' as jsonb), 'PUBLISHED')
                """);
        write("""
                insert into quiz_versions (id, created_at, updated_at, quiz_id, tenant_id, version_label, version_number)
                values ('qz-st-v1', now(), now(), 'qz-st', 'tenant-stamps', 'v1', 1)
                """);
        write("""
                insert into quiz_version_questions (id, created_at, updated_at, quiz_version_id, tenant_id, runtime_question_id, kind, order_index, body, answer_key)
                select 'qz-st-q' || n, now(), now(), 'qz-st-v1', 'tenant-stamps', 'r' || n, 'single_choice', n, cast('{}' as jsonb), cast('{}' as jsonb)
                from generate_series(1, 10) n
                """);
        write("""
                insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, quiz_id, subject_id, due_at, status, title, assigned_by, recipient_mode)
                select 'as-st-' || n, now() - interval '20 days', now(), 'tenant-stamps', 'class-st', 'qz-st', 'sub_math', now() + interval '9 days', 'active',
                       'Bài ' || n, 'usr-st-0', 'CLASS'
                from generate_series(1, 40) n
                """);
        // Both students hand in the same work: one is then read by the old way (every read scans), the other through the stamps.
        for (int day = 9; day >= 1; day--) handIn(day, 10 - day, 7 + day % 4);
    }

    @AfterEach
    void clean() {
        new TransactionTemplate(transactions).executeWithoutResult(s -> {
            for (String table : TABLES) jdbc.update("delete from " + table + " where tenant_id = ?", TENANT);
        });
    }

    @Test
    void readsWithNothingNewScanNothingAndPayTheSame() {
        wallets.myWallet(TENANT, "usr-st-1");
        int coins = wallets.myWallet(TENANT, "usr-st-1").coins();
        assertThat(coins).isPositive();

        // A scan would write a missing row again; the rows stay missing, so nothing was scanned.
        write("delete from student_wallet_ledger where tenant_id = 'tenant-stamps' and assignment_id = 'as-st-1'");
        write("delete from student_pet_ledger where tenant_id = 'tenant-stamps' and assignment_id = 'as-st-1'");
        pets.myPet(TENANT, "usr-st-1");
        wallets.myWallet(TENANT, "usr-st-1");
        for (String table : List.of("student_pet_ledger", "student_wallet_ledger")) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ? and assignment_id = 'as-st-1'", Integer.class, TENANT)).isZero();
        }

        handIn(0, 20, 9);
        assertThat(wallets.myWallet(TENANT, "usr-st-1").coins()).as("a new hand-in is paid by the next read").isGreaterThan(coins);
    }

    @Test
    void aGradeChangeIsSeenByTheNextRead() {
        write("update lms_attempts set status = 'needs_review' where tenant_id = 'tenant-stamps' and assignment_id = 'as-st-9'");
        int waiting = wallets.myWallet(TENANT, "usr-st-1").coins();
        write("update lms_attempts set status = 'graded', updated_at = clock_timestamp() where tenant_id = 'tenant-stamps' and assignment_id = 'as-st-9'");
        assertThat(wallets.myWallet(TENANT, "usr-st-1").coins()).isGreaterThan(waiting);
    }

    @Test
    void theLedgersAreTheSameHoweverTheReadsAndTheJobInterleave() {
        for (int n = 21; n <= 24; n++) {
            handIn(0, n, 5 + n % 5);
            // Student 1 as before: every step scans the whole season.
            pets.append(TENANT, "s-st-1", RankEngine.Season.at(Instant.now()));
            ranks.recompute(TENANT, "s-st-1", Instant.now());
            new TransactionTemplate(transactions).executeWithoutResult(t -> wallets.append(TENANT, "s-st-1"));
            // Student 2 through reads, the job and reads again.
            pets.myPet(TENANT, "usr-st-2");
            ranks.recompute(TENANT, "s-st-2", Instant.now());
            wallets.sync(TENANT, "s-st-2");
            wallets.myWallet(TENANT, "usr-st-2");
            pets.myPet(TENANT, "usr-st-2");
        }
        assertThat(rows("student_pet_ledger", "assignment_id, kind, warmth_delta, growth_delta, seeds_delta, bonus_pct, streak", "s-st-2"))
                .isNotEmpty().isEqualTo(rows("student_pet_ledger", "assignment_id, kind, warmth_delta, growth_delta, seeds_delta, bonus_pct, streak", "s-st-1"));
        assertThat(rows("student_wallet_ledger", "assignment_id, kind, correct, coins_delta, gems_delta, day", "s-st-2"))
                .isNotEmpty().isEqualTo(rows("student_wallet_ledger", "assignment_id, kind, correct, coins_delta, gems_delta, day", "s-st-1"));
        assertThat(rows("student_rank_lp_change", "assignment_id, kind, delta, lp_after", "s-st-2"))
                .isNotEmpty().isEqualTo(rows("student_rank_lp_change", "assignment_id, kind, delta, lp_after", "s-st-1"));
        StudentWalletResponse wallet = wallets.myWallet(TENANT, "usr-st-2");
        assertThat(wallet.coins()).isEqualTo(wallets.myWallet(TENANT, "usr-st-1").coins());
    }

    private List<Map<String, Object>> rows(String table, String columns, String studentId) {
        return jdbc.queryForList("select " + columns + " from " + table + " where tenant_id = ? and student_id = ? order by 1 nulls last, 2, 3, 4, 5"
                .replace(", 5", columns.split(",").length > 4 ? ", 5" : ""), TENANT, studentId);
    }

    /** Both students hand in assignment {@code n} with {@code right} of 10, {@code daysAgo} days ago. */
    private void handIn(int daysAgo, int n, int right) {
        write("""
                insert into lms_attempts (id, tenant_id, assignment_id, quiz_id, student_id, status, score, max_score, percent, passed, total_questions,
                    submitted_count, late, started_at, submitted_at, updated_at)
                select 'at-st-%1$d-' || s, 'tenant-stamps', 'as-st-%1$d', 'qz-st', 's-st-' || s, 'graded', %2$d, 10, %2$d * 10, true, 10, 10, false,
                       now() - interval '%3$d days' - interval '20 minutes', now() - interval '%3$d days', clock_timestamp()
                from generate_series(1, 2) s
                """.formatted(n, right, daysAgo));
        write("""
                insert into attempt_answers (attempt_id, quiz_version_question_id, tenant_id, correct)
                select 'at-st-%1$d-' || s, 'qz-st-q' || q, 'tenant-stamps', q <= %2$d from generate_series(1, 2) s, generate_series(1, 10) q
                """.formatted(n, right));
    }

    private void write(String sql) {
        new TransactionTemplate(transactions).executeWithoutResult(s -> jdbc.update(sql));
    }
}
