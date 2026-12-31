package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.time.OffsetDateTime;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Who may message whom: a student and their class's teachers, nobody else. */
@Testcontainers(disabledWithoutDocker = true)
class ChatAccessPolicyIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_chat")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    static JdbcTemplate jdbc;
    static ChatAccessPolicy policy;

    @BeforeAll
    static void seed() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK)
                .load()
                .migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));

        for (String id : new String[] {"a", "b", "c", "d", "gone", "preview", "t1", "t2", "idle", "assigner", "cal",
                "past", "draft", "outsider",
                "admin", "e"}) {
            jdbc.update("insert into users (id, created_at, updated_at, tenant_id, full_name, email, status)"
                    + " values (?, now(), now(), 't', ?, ?, 'ACTIVE')", id, "Name " + id, id + "@x.test");
        }
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name) values ('school', now(), now(), 't', 'School')");
        classroom("9A1", "t1");
        classroom("9A2", null);
        classTeacher("t", "9A2", "t2");
        jdbc.update("update users set status = 'INACTIVE' where id = 'idle'");
        classTeacher("t", "9A1", "idle");
        classroom("9A9", "t1");
        classTeacher("t", "9A9", "t2");
        jdbc.update("update academic_classes set status = 'ARCHIVED' where id = '9A9'");

        jdbc.update("insert into curriculum_subjects (id, created_at, updated_at, tenant_id, code, name)"
                + " values ('subject', now(), now(), 't', 'MATH', 'Math')");
        jdbc.update("insert into teaching_schedule_batches (id, tenant_id, school_id, apply_from, repeat_weeks)"
                + " values ('batch', 't', 'school', current_date, 1)");
        // Both role stores count; past, draft and outsider are teachers so only the rule under test blocks them.
        for (String teacher : new String[] {"assigner", "past", "draft", "outsider"}) {
            jdbc.update("insert into user_roles (user_id, role_id) values (?, 'role_lms_teacher')", teacher);
        }
        roleAssignment("cal", "role_lms_teacher", false);
        roleAssignment("admin", "role_lms_teacher", true); // revoked: no longer a teacher
        assignment("t", "hw", "9A1", "assigner");
        assignment("t", "hw-admin", "9A1", "admin");
        event("t", "e-admin", "9A1", "admin", "PUBLISHED", 0);
        event("t", "e-cal", "9A2", "cal", "PUBLISHED", 0);
        event("t", "e-past", "9A2", "past", "PUBLISHED", 60);
        event("t", "e-draft", "9A2", "draft", "DRAFT", 0);

        // Tenant u points at the same class and user ids: none of it may count inside tenant t.
        classTeacher("u", "9A1", "outsider");
        assignment("u", "hw-u", "9A1", "outsider");
        event("u", "e-u", "9A1", "outsider", "PUBLISHED", 0);
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, auth_user_id,"
                + " full_name, status) values ('s-u', now(), now(), 'u', '9A1', 'd', 'Other tenant', 'ACTIVE')");

        LmsStudentIdentityLookup identities = mock(LmsStudentIdentityLookup.class);
        when(identities.byAuthUser(anyString(), anyString())).thenReturn(StudentIdentity.NONE);
        student(identities, "a", "9A1", "ACTIVE", false);
        student(identities, "b", "9A1", "ACTIVE", false);
        student(identities, "c", "9A2", "ACTIVE", false);
        student(identities, "gone", "9A1", "INACTIVE", false);
        student(identities, "preview", "9A1", "ACTIVE", true);
        student(identities, "d", "9A9", "ACTIVE", false);
        student(identities, "e", "9A9", "ACTIVE", false);
        policy = new ChatAccessPolicy(jdbc, identities);
    }

    private static void classroom(String id, String homeroom) {
        jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, status, homeroom_teacher_id)"
                + " values (?, now(), now(), 't', 'school', ?, 'ACTIVE', ?)", id, "Lớp " + id, homeroom);
    }

    private static void classTeacher(String tenant, String classId, String teacher) {
        jdbc.update("insert into class_teachers (id, created_at, updated_at, tenant_id, academic_class_id, teacher_user_id)"
                + " values (?, now(), now(), ?, ?, ?)", tenant + classId + teacher, tenant, classId, teacher);
    }

    private static void roleAssignment(String user, String role, boolean revoked) {
        jdbc.update("insert into user_role_assignments (id, tenant_id, user_id, role_id, scope_type, assigned_by, revoked_at)"
                + " values (?, 't', ?, ?, 'TENANT', ?, case when ? then now() end)",
                "ra-" + user, user, role, user, revoked);
    }

    private static void assignment(String tenant, String id, String classId, String teacher) {
        jdbc.update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, assigned_by)"
                + " values (?, now(), now(), ?, ?, ?)", id, tenant, classId, teacher);
    }

    private static void event(String tenant, String id, String classId, String teacher, String status, int daysAgo) {
        OffsetDateTime end = OffsetDateTime.now().minusDays(daysAgo);
        jdbc.update("insert into teaching_schedule_events (id, tenant_id, batch_id, school_id, academic_class_id,"
                + " subject_id, start_at, end_at, weekday, status) values (?, ?, 'batch', 'school', ?, 'subject', ?, ?, 1, ?)",
                id, tenant, classId, end.minusHours(1), end, status);
        jdbc.update("insert into teaching_schedule_event_teachers (id, tenant_id, event_id, teacher_user_id, role)"
                + " values (?, ?, ?, ?, 'MAIN')", "l-" + id, tenant, id, teacher);
    }

    private static void student(LmsStudentIdentityLookup identities, String user, String classId, String status,
            boolean preview) {
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, academic_class_id, auth_user_id,"
                + " full_name, status, preview) values (?, now(), now(), 't', ?, ?, ?, ?, ?)",
                "s-" + user, classId, user, "HS " + user, status, preview);
        when(identities.byAuthUser("t", user))
                .thenReturn(new StudentIdentity("s-" + user, user, classId, null, "HS " + user, status));
    }

    @Test
    void onlyStudentsAndTheirClassTeachersMayMessageEachOther() {
        assertThat(policy.canDirect("t", "a", "b")).as("classmates").isFalse();
        assertThat(policy.canDirect("t", "a", "c")).isFalse();
        assertThat(policy.canDirect("t", "a", "t1")).isTrue();
        assertThat(policy.canDirect("t", "t1", "a")).isTrue();
        assertThat(policy.canDirect("t", "a", "t2")).isFalse();
        assertThat(policy.canDirect("t", "t2", "c")).isTrue();
        assertThat(policy.canDirect("t", "t1", "t2")).isFalse();
        assertThat(policy.canDirect("t", "a", "a")).isFalse();
        assertThat(policy.canDirect("other", "t1", "a")).isFalse();
        for (String hidden : new String[] {"gone", "preview"}) {
            assertThat(policy.canDirect("t", hidden, "a")).as(hidden).isFalse();
            assertThat(policy.canDirect("t", "a", hidden)).as(hidden).isFalse();
        }
    }

    @Test
    void contactsCarryNameRoleAndClass() {
        assertThat(policy.contacts("t", "a")).containsExactlyInAnyOrder(
                new ChatContact("b", "HS b", "STUDENT", "9A1", "Lớp 9A1"),
                new ChatContact("t1", "Name t1", "TEACHER", "9A1", "Lớp 9A1"),
                new ChatContact("assigner", "Name assigner", "TEACHER", "9A1", "Lớp 9A1"));
        assertThat(policy.contacts("t", "t2"))
                .containsExactly(new ChatContact("c", "HS c", "STUDENT", "9A2", "Lớp 9A2"));
    }

    @Test
    void sharedClassAndClassTeachers() {
        assertThat(policy.sharedClassId("t", "t2", "c")).contains("9A2");
        assertThat(policy.sharedClassId("t", "a", "c")).isEmpty();
        assertThat(policy.homeroomTeacherIds("t", "9A1")).containsExactly("t1");
        assertThat(policy.homeroomTeacherIds("t", "9A2")).isEmpty(); // t2 is only assigned
        assertThat(policy.homeroomTeacherIds("t", "9A9")).isEmpty(); // archived
        assertThat(policy.homeroomTeacherIds("other", "9A1")).isEmpty();
    }

    @Test
    void inactiveTeacherCanNeitherSendNorReceive() {
        assertNoMessaging("idle", "a");
        assertThat(policy.contacts("t", "idle")).isEmpty();
    }

    @Test
    void archivedClassGrantsNothing() {
        assertNoMessaging("t1", "d");
        assertNoMessaging("t2", "d");
        assertThat(policy.canDirect("t", "e", "d")).isFalse();
        assertThat(policy.contacts("t", "d")).isEmpty();
    }

    @Test
    void assigningHomeworkOrTeachingARecentPublishedLessonMakesATeacher() {
        for (String[] pair : new String[][] {{"assigner", "a"}, {"cal", "c"}}) {
            assertThat(policy.canDirect("t", pair[0], pair[1])).as(pair[0]).isTrue();
            assertThat(policy.canDirect("t", pair[1], pair[0])).as(pair[0]).isTrue();
        }
        assertNoMessaging("past", "c");
        assertNoMessaging("draft", "c");
    }

    @Test
    void assigningOrTeachingALessonWithoutATeacherRoleGrantsNothing() {
        assertNoMessaging("admin", "a");
        assertThat(policy.contacts("t", "a")).extracting(ChatContact::userId).doesNotContain("admin");
        assertThat(policy.contacts("t", "admin")).isEmpty();
    }

    @Test
    void anotherTenantsRowsGrantNothing() {
        assertNoMessaging("outsider", "a");
        assertThat(policy.contacts("t", "t1")).extracting(ChatContact::userId).containsExactlyInAnyOrder("a", "b");
    }

    private static void assertNoMessaging(String teacher, String student) {
        assertThat(policy.canDirect("t", teacher, student)).as(teacher + " -> " + student).isFalse();
        assertThat(policy.canDirect("t", student, teacher)).as(student + " -> " + teacher).isFalse();
    }
}
