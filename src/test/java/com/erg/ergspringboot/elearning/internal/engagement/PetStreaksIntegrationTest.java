package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.LmsStatePolicy;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The set-based streak query must return exactly what the per-student one returned. The old statement is kept here as the
 * reference, on data that reaches every branch: assignments for the whole class without recipient rows, chosen students,
 * a mode without anyone, drafts, no due date, opened after the due day, late and empty hand-ins, a student who changed class.
 */
@ActiveProfiles("test")
@SpringBootTest
class PetStreaksIntegrationTest {

    private static final String TENANT = "tenant-pet-streaks";

    private static final String PER_STUDENT = """
            select p.student_id, p.streak, p.streak_day, due.day
            from student_pet p
            left join lateral (
                select distinct w.day
                from lms_assignments asg
                cross join lateral (select cast(timezone(:zone, asg.due_at) as date) as day) w
                where asg.tenant_id = p.tenant_id and asg.due_at is not null
                  and lower(asg.status) in ('assigned', 'active', 'published')
                  and asg.due_at >= cast(p.streak_day + 1 as timestamp) at time zone :zone
                  and asg.due_at < cast(:today as timestamp) at time zone :zone
                  and coalesce(asg.start_at, asg.created_at) < cast(w.day + 1 as timestamp) at time zone :zone
                  and (exists (select 1 from assignment_recipients r
                               where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id and r.student_id = p.student_id)
                       or lower(coalesce(asg.recipient_mode, 'class')) = 'class'
                          and not exists (select 1 from assignment_recipients r where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id)
                          and exists (select 1 from lms_students st where st.tenant_id = asg.tenant_id and st.id = p.student_id
                                        and st.academic_class_id = asg.academic_class_id))
                  and not exists (select 1 from lms_attempts a
                                  where a.tenant_id = asg.tenant_id and a.assignment_id = asg.id and a.student_id = p.student_id
                                    and a.submitted_at < cast(w.day + 1 as timestamp) at time zone :zone
                                    and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0)
            ) due on true
            where p.tenant_id = :t and p.student_id in (:ids) and p.streak > 0 and p.streak_day is not null
            """;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @AfterEach
    void clean() {
        new TransactionTemplate(transactions).executeWithoutResult(s -> {
            for (String table : List.of("lms_attempts", "assignment_recipients", "lms_assignments", "student_pet", "lms_students",
                    "academic_classes", "education_units", "users")) {
                jdbc.update("delete from " + table + " where tenant_id = ?", TENANT);
            }
        });
    }

    @Test
    void setBasedStreaksEqualThePerStudentOnes() {
        new TransactionTemplate(transactions).executeWithoutResult(s -> seed());
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        List<String> ids = jdbc.queryForList("select id from lms_students where tenant_id = ?", String.class, TENANT);
        MapSqlParameterSource params = new MapSqlParameterSource("t", TENANT).addValue("ids", ids)
                .addValue("today", LocalDate.now(LeaderboardXp.ZONE)).addValue("zone", LeaderboardXp.ZONE.getId())
                .addValue("states", LmsStatePolicy.completedAttemptStates());

        List<String> before = rows(named, PER_STUDENT, params);
        List<String> after = rows(named, PetStreaks.STREAKS, params);

        assertThat(after).isEqualTo(before);
        assertThat(before).as("students with and without an open day").anyMatch(row -> row.endsWith("|null"))
                .anyMatch(row -> !row.endsWith("|null"));
        assertThat(jdbc.queryForObject("""
                select count(*) from lms_assignments a where a.tenant_id = ? and lower(a.recipient_mode) = 'class' and a.due_at < now()
                  and not exists (select 1 from assignment_recipients r where r.assignment_id = a.id)""", Integer.class, TENANT))
                .as("whole-class work without recipient rows is in the data").isPositive();
        assertThat(named.query(PetStreaks.STREAKS, params.addValue("ids", List.of("nobody")), (rs, n) -> 1)).isEmpty();
    }

    private static List<String> rows(NamedParameterJdbcTemplate named, String sql, MapSqlParameterSource params) {
        return named.query(sql, params, (rs, n) -> rs.getString(1) + "|" + rs.getInt(2) + "|" + rs.getString(3) + "|" + rs.getString(4))
                .stream().sorted().toList();
    }

    /** 3 classes of 8, 36 assignments each due 1 to 36 days ago; hashtext spreads the special cases without randomness. */
    private void seed() {
        jdbc.update("""
                insert into education_units (id, created_at, updated_at, name, slug, type, status, tenant_id)
                values ('ps-school', now(), now(), 'PS School', 'ps-school', 'SCHOOL', 'ACTIVE', ?)""", TENANT);
        jdbc.update("""
                insert into users (id, created_at, updated_at, tenant_id, full_name, email, status)
                values ('ps-teacher', now(), now(), ?, 'PS Teacher', 'ps-teacher@x.test', 'ACTIVE')""", TENANT);
        jdbc.update("""
                insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, grade, academic_year, status)
                select 'ps-class-' || c, now(), now(), ?, 'ps-school', 'PS ' || c, '6', '2026-2027', 'ACTIVE' from generate_series(1, 3) c""", TENANT);
        jdbc.update("""
                insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, student_code, full_name, status,
                                          metrics)
                select 'ps-student-' || c || '-' || n, now(), now(), ?, 'ps-school', 'ps-class-' || c, 'PS-' || c || '-' || n, 'HS ' || n, 'ACTIVE',
                       '{}'::jsonb
                from generate_series(1, 3) c cross join generate_series(1, 8) n""", TENANT);
        jdbc.update("""
                insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, student_ids, due_at, status,
                                             assigned_by, recipient_mode, attempt_limit, start_at, title, idempotency_key, recipient_count)
                select 'ps-asg-' || c || '-' || a, now() - interval '60 days', now(), ?, 'ps-class-' || c, '[]'::jsonb,
                       case when a % 13 = 0 then null else date_trunc('day', now()) - (a || ' days')::interval + ((a * 5) % 24 || ' hours')::interval end,
                       case when a % 11 = 0 then 'DRAFT' when a % 3 = 0 then 'ASSIGNED' else 'PUBLISHED' end, 'ps-teacher',
                       case when a % 4 = 1 then 'STUDENTS' else 'CLASS' end, 3,
                       case when a % 17 = 0 then now() + interval '1 day' else now() - interval '50 days' end,
                       'PS ' || c || '-' || a, 'ps-key-' || c || '-' || a, 8
                from generate_series(1, 3) c cross join generate_series(1, 36) a""", TENANT);
        // a % 4 = 0: whole class, no recipient rows. a % 4 = 1: chosen students (a % 8 = 5: nobody). Otherwise a row per student.
        jdbc.update("""
                insert into assignment_recipients (id, created_at, updated_at, assignment_id, tenant_id, student_id, class_id, source_mode)
                select 'ps-rec-' || a.id || '-' || st.id, now(), now(), a.id, a.tenant_id, st.id, a.academic_class_id, 'class'
                from lms_assignments a join lms_students st on st.tenant_id = a.tenant_id and st.academic_class_id = a.academic_class_id
                where a.tenant_id = ? and right(a.id, 2) not in ('-4', '-8', '12', '16', '20', '24', '28', '32', '36', '-5', '13', '21', '29')
                  and (lower(a.recipient_mode) = 'class' or hashtext(a.id || st.id) % 3 <> 0)""", TENANT);
        jdbc.update("""
                insert into lms_attempts (id, tenant_id, assignment_id, student_id, status, answers, score, max_score, percent, passed,
                                          started_at, submitted_at, updated_at, class_id, mode, submitted_count, total_questions)
                select 'ps-att-' || a.id || '-' || st.id, a.tenant_id, a.id, st.id,
                       case when hashtext(a.id || st.id || 's') % 9 = 0 then 'abandoned' else 'graded' end, '{}'::jsonb, 8, 10, 80, true,
                       a.due_at - interval '2 days',
                       a.due_at + case when hashtext(a.id || st.id || 'l') % 5 = 0 then interval '3 days' else interval '-1 hour' end,
                       now(), a.academic_class_id, 'ONLINE', case when hashtext(a.id || st.id || 'c') % 7 = 0 then 0 else 8 end, 10
                from lms_assignments a join lms_students st on st.tenant_id = a.tenant_id and st.academic_class_id = a.academic_class_id
                where a.tenant_id = ? and a.due_at is not null and hashtext(a.id || st.id) % 4 <> 0""", TENANT);
        jdbc.update("""
                insert into student_pet (tenant_id, student_id, streak, streak_day)
                select tenant_id, id, case when right(id, 1) = '8' then 0 else 2 end,
                       case right(id, 1) when '7' then null when '6' then current_date - 1 else current_date - (1 + abs(hashtext(id)) % 30) end
                from lms_students where tenant_id = ?""", TENANT);
        // Changed class after the work was given: recipient rows stay with the old class, whole-class work follows the new one.
        jdbc.update("update lms_students set academic_class_id = 'ps-class-2' where tenant_id = ? and id = 'ps-student-1-1'", TENANT);
    }
}
