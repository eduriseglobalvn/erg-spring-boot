package com.erg.ergspringboot.lms.internal.activity;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivityDay;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivityResponse;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityResponses.HomeActivitySoFar;
import com.erg.ergspringboot.lms.internal.activity.HomeActivityRollup.Delta;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.sql.DriverManager;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * #254: V250 backfills the home activity rollups from the attempts, a hand-in adds to them, the nightly rebuild gives
 * the same numbers, and a teacher reads only the classes they teach.
 */
@Testcontainers(disabledWithoutDocker = true)
class HomeActivityRollupIntegrationTest {

    private static final String TENANT = "tenant-home";
    private static final LocalDate TODAY = LocalDate.now(HomeActivityReader.ZONE);

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_home_activity")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    private NamedParameterJdbcTemplate jdbc;

    @Test
    void backfillIncrementsRebuildAndScope() throws Exception {
        flyway().target(MigrationVersion.fromVersion("249")).load().migrate();
        // One session for the whole test: the source tables are FORCE RLS, so the owner needs the maintenance flag too.
        var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new NamedParameterJdbcTemplate(new SingleConnectionDataSource(connection, true));
        jdbc.getJdbcTemplate().execute("select set_config('app.maintenance_mode', 'true', false)");
        seedSchools();
        LocalDate earlier = TODAY.minusDays(3);
        attempt("old-1", TENANT, "asg-a-train", "stu-a1", "class-a", "graded", 80.0, earlier, "09:10");
        attempt("old-2", TENANT, "asg-a-train", "stu-a1", "class-a", "graded", 60.0, earlier, "09:40");
        attempt("old-3", TENANT, "asg-b", "stu-b1", "class-b", "needs_review", null, earlier, "10:05");
        attempt("old-preview", TENANT, "asg-a-train", "stu-preview", "class-a", "graded", 100.0, earlier, "09:15");
        attempt("old-running", TENANT, "asg-a-train", "stu-a2", "class-a", "in_progress", null, null, null);
        attempt("old-too-old", TENANT, "asg-c", "stu-c1", "class-c", "graded", 100.0, TODAY.minusDays(100), "09:00");

        assertThat(flyway().load().migrate().success).isTrue();

        // The 90-day backfill: two hand-ins of one student are one active student; the test student never counts.
        assertThat(daily(earlier, "class-a", "training")).containsExactly(2, 140.0, 2);
        assertThat(daily(earlier, "class-b", "training")).containsExactly(1, 0.0, 0);
        assertThat(count("lms_activity_daily")).isEqualTo(2);
        assertThat(count("lms_activity_student_days")).isEqualTo(2);
        assertThat(jdbc.queryForObject("select submissions from lms_activity_hourly where class_id = 'class-a' and hour = 9",
                new MapSqlParameterSource(), Integer.class)).isEqualTo(2);

        // Hand-ins of today reach the rollups through the increments.
        HomeActivityRollup rollup = new HomeActivityRollup(jdbc, (TransactionTemplate) null, null, (ClusterJobLock) null, true);
        attempt("new-1", TENANT, "asg-a-test", "stu-a2", "class-a", "graded", 90.0, TODAY, "08:15");
        attempt("new-2", TENANT, "asg-a-train", "stu-a2", "class-a", "submitted", 70.0, TODAY, "08:20");
        attempt("new-3", TENANT, "asg-c", "stu-c1", "class-c", "needs_review", null, TODAY, "08:30");
        attempt("new-other-tenant", "tenant-other", "asg-x", "stu-x1", "class-x", "graded", 100.0, TODAY, "08:40");
        List<Delta> deltas = rollup.apply(List.of("new-1", "new-2", "new-3", "new-other-tenant", "old-running"), List.of());
        assertThat(deltas).hasSize(4);
        assertThat(deltas).filteredOn(delta -> "class-a".equals(delta.classId()) && "testing".equals(delta.kind()))
                .singleElement().satisfies(delta -> {
                    assertThat(delta.submissions()).isEqualTo(1);
                    assertThat(delta.activeStudents()).isEqualTo(1); // the student's first hand-in of the day
                    assertThat(delta.hour()).isEqualTo(8);
                });
        assertThat(deltas).filteredOn(delta -> "class-a".equals(delta.classId()) && "training".equals(delta.kind()))
                .singleElement().satisfies(delta -> assertThat(delta.activeStudents()).isZero());
        assertThat(daily(TODAY, "class-c", "training")).containsExactly(1, 0.0, 0);

        // The manual grade makes the score final: it adds the score, not a second hand-in.
        jdbc.getJdbcTemplate().update("update lms_attempts set status = 'graded', percent = 50 where id = 'new-3'");
        assertThat(rollup.apply(List.of(), List.of("new-3"))).singleElement()
                .satisfies(delta -> assertThat(delta.submissions()).isZero());
        assertThat(daily(TODAY, "class-c", "training")).containsExactly(1, 50.0, 1);

        HomeActivityReader reader = new HomeActivityReader(jdbc);
        HomeActivityResponse admin = reader.read(access(List.of("*"), List.of("*")), 30, null);
        assertThat(admin.today()).isEqualTo(TODAY.toString());
        assertThat(admin.days()).hasSize(30);
        assertThat(admin.days().getLast()).isEqualTo(new HomeActivityDay(TODAY.toString(), 2, 1, 210.0, 3, 2));
        assertThat(admin.days().get(26)).isEqualTo(new HomeActivityDay(earlier.toString(), 3, 0, 140.0, 2, 2));
        assertThat(admin.days().getFirst().activeStudents()).isNull();
        assertThat(admin.hours()).hasSize(24);
        assertThat(admin.hours().get(8).today()).isEqualTo(3);
        assertThat(admin.hours().get(9).average()).isEqualTo(0.29); // 2 hand-ins over the 7 days before today
        assertThat(admin.schools()).extracting(school -> school.schoolId() + school.submissions())
                .containsExactly("school-1[0, 0, 0, 3, 0, 0, 2]", "school-2[0, 0, 0, 0, 0, 0, 1]");

        // A teacher sees only the classes they teach, whatever school filter they send.
        HomeActivityResponse teacher = reader.read(access(List.of(), List.of("class-a")), null, null);
        assertThat(teacher.days()).hasSize(90);
        assertThat(teacher.days().getLast()).isEqualTo(new HomeActivityDay(TODAY.toString(), 1, 1, 160.0, 2, 1));
        assertThat(teacher.days().get(86).practice()).isEqualTo(2);
        assertThat(teacher.schools()).extracting(school -> school.schoolId()).containsExactly("school-1");
        HomeActivityResponse outside = reader.read(access(List.of(), List.of("class-a")), 14, "school-2");
        assertThat(outside.days()).allSatisfy(day -> assertThat(day.practice() + day.test()).isZero());
        assertThat(outside.schools()).isEmpty();
        // A school's manager sees every class of that school, the admin's school filter the same.
        assertThat(reader.read(access(List.of("school-2"), List.of("*")), 14, null).days().getLast())
                .isEqualTo(new HomeActivityDay(TODAY.toString(), 1, 0, 50.0, 1, 1));
        assertThat(reader.read(access(List.of("*"), List.of("*")), 14, "school-2").days().getLast())
                .isEqualTo(new HomeActivityDay(TODAY.toString(), 1, 0, 50.0, 1, 1));

        // The rebuild recounts from the attempts and lands on the same numbers.
        jdbc.getJdbcTemplate().query("select erg_rebuild_lms_activity(current_date - 7, current_date + 1)", row -> { });
        assertThat(reader.read(access(List.of("*"), List.of("*")), 30, null)).isEqualTo(admin);

        // Homework due at 23:59:59 that the sweep collects after midnight counts on the day it was due...
        LocalDate due = TODAY.minusDays(1);
        attempt("swept", TENANT, "asg-c", "stu-c1", "class-c", "submitted", 40.0, TODAY, "00:04");
        late("swept", null, due + "T23:59:59+07:00", false);
        // ...while a student's own late hand-in, and a deadline nobody can read, keep the real time.
        attempt("own-late", TENANT, "asg-b", "stu-b1", "class-b", "submitted", 50.0, TODAY, "00:05");
        late("own-late", "key-1", due + "T23:59:59+07:00", false);
        attempt("bad-deadline", TENANT, "asg-b", "stu-b1", "class-b", "submitted", 50.0, TODAY, "00:06");
        late("bad-deadline", null, "not a time", false);
        // A test the teacher ended just before midnight is not late, but it is collected by the sweep too.
        attempt("ended", TENANT, "asg-c", "stu-c1", "class-c", "submitted", 60.0, TODAY, "00:02");
        late("ended", null, due + "T16:58:00Z", true);
        assertThat(rollup.apply(List.of("swept", "own-late", "bad-deadline", "ended"), List.of()))
                .extracting(delta -> delta.classId() + " " + delta.day() + " " + delta.hour() + "h " + delta.submissions())
                .containsExactlyInAnyOrder("class-c " + due + " 23h 2", "class-b " + TODAY + " 0h 2");
        assertThat(daily(due, "class-c", "training")).containsExactly(2, 100.0, 2);

        // The same weekday last week, up to this time of day: 07:30 takes all of 6h and half of 7h.
        LocalDate lastWeek = TODAY.minusDays(7);
        attempt("week-1", TENANT, "asg-a-train", "stu-a1", "class-a", "graded", 80.0, lastWeek, "06:50");
        attempt("week-2", TENANT, "asg-a-train", "stu-a2", "class-a", "graded", 80.0, lastWeek, "07:10");
        attempt("week-3", TENANT, "asg-a-train", "stu-a2", "class-a", "graded", 80.0, lastWeek, "07:50");
        attempt("week-4", TENANT, "asg-b", "stu-b1", "class-b", "graded", 80.0, lastWeek, "15:00");
        rollup.apply(List.of("week-1", "week-2", "week-3", "week-4"), List.of());
        Clock morning = Clock.fixed(TODAY.atTime(7, 30).atZone(HomeActivityReader.ZONE).toInstant(), HomeActivityReader.ZONE);
        HomeActivityReader early = new HomeActivityReader(jdbc, morning);
        HomeActivityResponse counted = early.read(access(List.of("*"), List.of("*")), 14, null);
        assertThat(counted.lastWeekSoFar()).isEqualTo(new HomeActivitySoFar(2, 2)); // 1 + 2 * 0.5; 1 + 0.5 rounded up
        assertThat(counted.days().get(6).activeStudents()).isEqualTo(3);

        jdbc.getJdbcTemplate().query("select erg_rebuild_lms_activity(current_date - 8, current_date + 1)", row -> { });
        assertThat(early.read(access(List.of("*"), List.of("*")), 14, null)).isEqualTo(counted);
    }

    /** Marks a stored attempt as late (or ended by the teacher) with the deadline frozen at its start. */
    private void late(String id, String submitKey, String deadline, boolean endedByTeacher) {
        jdbc.update("""
                update lms_attempts set late = not :ended, submit_idempotency_key = :key,
                    policy_snapshot = jsonb_build_object('deadlineAt', cast(:deadline as text), 'endedByTeacher', :ended)
                where id = :id
                """, new MapSqlParameterSource("id", id).addValue("key", submitKey).addValue("deadline", deadline)
                .addValue("ended", endedByTeacher));
    }

    private void seedSchools() {
        for (String[] school : new String[][] {{"school-1", TENANT}, {"school-2", TENANT}, {"school-x", "tenant-other"}}) {
            update("insert into education_units (id, created_at, updated_at, tenant_id) values (:id, now(), now(), :tenant)",
                    school[0], school[1], null, null);
        }
        for (String[] row : new String[][] {{"class-a", TENANT, "school-1"}, {"class-b", TENANT, "school-1"},
                {"class-c", TENANT, "school-2"}, {"class-x", "tenant-other", "school-x"}}) {
            update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id) values (:id, now(), now(), :tenant, :a)",
                    row[0], row[1], row[2], null);
        }
        for (String[] row : new String[][] {{"stu-a1", TENANT, "class-a", "school-1"}, {"stu-a2", TENANT, "class-a", "school-1"},
                {"stu-b1", TENANT, "class-b", "school-1"}, {"stu-c1", TENANT, "class-c", "school-2"},
                {"stu-x1", "tenant-other", "class-x", "school-x"}}) {
            update("insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, school_id, status)"
                    + " values (:id, now(), now(), :tenant, :a, :b, 'active')", row[0], row[1], row[2], row[3]);
        }
        update("insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, school_id, status, preview)"
                + " values (:id, now(), now(), :tenant, :a, :b, 'active', true)", "stu-preview", TENANT, "class-a", "school-1");
        for (String[] row : new String[][] {{"asg-a-train", TENANT, "class-a", "training"}, {"asg-a-test", TENANT, "class-a", "testing"},
                {"asg-b", TENANT, "class-b", "training"}, {"asg-c", TENANT, "class-c", "training"},
                {"asg-x", "tenant-other", "class-x", "training"}}) {
            update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, kind)"
                    + " values (:id, now(), now(), :tenant, :a, :b)", row[0], row[1], row[2], row[3]);
        }
    }

    private void attempt(String id, String tenant, String assignmentId, String studentId, String classId, String status,
                         Double percent, LocalDate day, String time) {
        jdbc.update("""
                insert into lms_attempts (id, tenant_id, assignment_id, student_id, class_id, status, percent, submitted_at)
                values (:id, :tenant, :assignment, :student, :class, :status, :percent, :submitted)
                """, new MapSqlParameterSource("id", id).addValue("tenant", tenant).addValue("assignment", assignmentId)
                .addValue("student", studentId).addValue("class", classId).addValue("status", status)
                .addValue("percent", percent)
                .addValue("submitted", day == null ? null
                        : Timestamp.from(day.atTime(LocalTime.parse(time)).atZone(HomeActivityReader.ZONE).toInstant())));
    }

    private void update(String sql, String id, String tenant, String a, String b) {
        jdbc.update(sql, new MapSqlParameterSource("id", id).addValue("tenant", tenant).addValue("a", a).addValue("b", b));
    }

    /** submissions, score_sum, scored_count of one rollup row of the test tenant. */
    private List<Number> daily(LocalDate day, String classId, String kind) {
        return jdbc.queryForObject("""
                select submissions, score_sum, scored_count from lms_activity_daily
                where tenant_id = :tenant and day = :day and class_id = :class and kind = :kind
                """, new MapSqlParameterSource("tenant", TENANT).addValue("day", day).addValue("class", classId)
                .addValue("kind", kind), (row, number) -> List.<Number>of(row.getInt(1), row.getDouble(2), row.getInt(3)));
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table + " where tenant_id = :tenant",
                new MapSqlParameterSource("tenant", TENANT), Integer.class);
    }

    private static UserAccessContext access(List<String> schools, List<String> classes) {
        return new UserAccessContext("usr-home", TENANT, schools, classes, null, null);
    }

    private static FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK);
    }
}
