package com.erg.ergspringboot.lms.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassActivityReader.ActivityRow;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassActivityReader.ActivityStudent;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassActivityReader.ClassActivity;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

@ActiveProfiles("test")
@SpringBootTest
@Transactional
@EnabledIf("postgresProofDatabaseAvailable")
class LmsClassActivityIntegrationTest {

    private static final String T = "tenant-act";
    private static final Instant NOW = Instant.now();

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

    @Autowired private LmsClassActivityReader reader;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void handInsCarryTheirXpAndCoinsAndPreviewOrOtherClassesStayOut() {
        EducationUnit school = new EducationUnit();
        school.setId("school-act"); school.setTenantId(T); school.setName("Activity School"); school.setType("school");
        entityManager.persist(school);
        User teacher = new User();
        teacher.setId("teacher-act"); teacher.setTenantId(T); teacher.setEmail("teacher-act@example.test"); teacher.setFullName("teacher-act");
        teacher.setStatus("active"); teacher.setAccountType("teacher"); teacher.setMustChangePassword(false); teacher.setIsProfileCompleted(true);
        teacher.setRecoveryEmailVerified(false);
        entityManager.persist(teacher);
        classroom("class-act");
        classroom("class-other");
        student("st-a", "class-act", false);
        student("st-preview", "class-act", true);
        student("st-other", "class-other", false);
        Assignment homework = new Assignment();
        homework.setId("asg-act"); homework.setTenantId(T); homework.setAcademicClassId("class-act"); homework.setTitle("Bài 1");
        homework.setQuizId("qz_math_g6_base"); homework.setSubjectId("sub_math"); homework.setStatus("active");
        homework.setAssignedBy("teacher-act"); homework.setRecipientMode("CLASS");
        entityManager.persist(homework);
        attempt("att-1", "st-a", "asg-act", 70);
        attempt("att-2", "st-a", "asg-act", 60);
        attempt("att-self", "st-a", null, 50);
        attempt("att-preview", "st-preview", "asg-act", 40);
        attempt("att-other", "st-other", null, 30);
        entityManager.flush();
        lp("SUBMIT", "asg-act", null, 20);
        lp("REDO", "asg-act", "att-2", 5);
        lp("PRACTICE", "att-self", null, 3);
        lp("SEASON_RESET", null, null, -25); // a reset empties the rank, not the year's XP
        coins("EARN", "asg-act", null, 15);
        coins("REDO", "asg-act", "att-2", 6);
        coins("PRACTICE", null, "att-self", 12);
        jdbc.update("insert into student_wallet (tenant_id, student_id, coins) values (?, 'st-a', 33)", T);
        jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, T);

        ClassActivity activity = reader.activity(T, "class-act", NOW.minus(Duration.ofDays(60)), NOW);

        assertThat(activity.rows()).extracting(ActivityRow::attemptId, ActivityRow::kind, ActivityRow::attemptNumber,
                        ActivityRow::xp, ActivityRow::coins)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("att-self", "PRACTICE", 1, 3, 12),
                        org.assertj.core.groups.Tuple.tuple("att-2", "ASSIGNMENT", 2, 5, 6),
                        org.assertj.core.groups.Tuple.tuple("att-1", "ASSIGNMENT", 1, 20, 15));
        assertThat(activity.rows().get(2).title()).isEqualTo("Bài 1");
        assertThat(activity.truncated()).isFalse();
        assertThat(activity.students()).extracting(ActivityStudent::id).containsExactly("st-a");
        ActivityStudent a = activity.students().get(0);
        assertThat(a.assignmentAttempts()).isEqualTo(2);
        assertThat(a.practiceAttempts()).isEqualTo(1);
        assertThat(a.seasonXp()).isEqualTo(28);
        assertThat(a.coins()).isEqualTo(33);
        assertThat(a.lastActiveAt()).isEqualTo(activity.rows().get(0).submittedAt());

        assertThat(reader.activity(T, "class-act", NOW.minus(Duration.ofMinutes(35)), NOW).rows())
                .extracting(ActivityRow::attemptId).containsExactly("att-self");
    }

    private void classroom(String id) {
        Classroom c = new Classroom();
        c.setId(id); c.setTenantId(T); c.setSchoolId("school-act"); c.setName(id); c.setGrade("6"); c.setAcademicYear("2026");
        c.setStatus("active");
        entityManager.persist(c);
    }

    private void student(String id, String classId, boolean preview) {
        Student s = new Student();
        s.setId(id); s.setTenantId(T); s.setSchoolId("school-act"); s.setAcademicClassId(classId); s.setStudentCode(id);
        s.setFullName(id); s.setUsername(id); s.setEmail(id + "@example.test"); s.setStatus("active"); s.setPreview(preview);
        entityManager.persist(s);
    }

    /** Hand-ins 10 minutes apart in insert order, all inside the last hour. */
    private int minutes = 60;

    private void attempt(String id, String studentId, String assignmentId, double percent) {
        OffsetDateTime at = NOW.atOffset(ZoneOffset.UTC).minusMinutes(minutes -= 10);
        Attempt a = new Attempt();
        a.setId(id); a.setTenantId(T); a.setAssignmentId(assignmentId); a.setQuizId("qz_math_g6_base"); a.setStudentId(studentId);
        a.setStatus("submitted"); a.setPercent(percent); a.setScore(percent / 10); a.setMaxScore(10.0D); a.setPassed(true);
        a.setStartedAt(at.minusMinutes(5)); a.setSubmittedAt(at); a.setUpdatedAt(at);
        entityManager.persist(a);
    }

    private void lp(String kind, String assignmentId, String attemptId, int delta) {
        jdbc.update("""
                insert into student_rank_lp_change (id, tenant_id, student_id, season_key, assignment_id, kind, delta, reasons, lp_after, at, attempt_id)
                values (?, ?, 'st-a', ?, ?, ?, ?, '', 0, ?, ?)""",
                java.util.UUID.randomUUID().toString(), T, "2027-01-15", assignmentId, kind, delta,
                Timestamp.from(NOW), attemptId);
    }

    private void coins(String kind, String assignmentId, String attemptId, int delta) {
        jdbc.update("""
                insert into student_wallet_ledger (id, tenant_id, student_id, kind, assignment_id, attempt_id, coins_delta, day, at)
                values (?, ?, 'st-a', ?, ?, ?, ?, current_date, ?)""",
                java.util.UUID.randomUUID().toString(), T, kind, assignmentId, attemptId, delta, Timestamp.from(NOW));
    }
}
