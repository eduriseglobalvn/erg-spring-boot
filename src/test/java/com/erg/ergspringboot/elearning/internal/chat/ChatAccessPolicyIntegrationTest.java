package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Who may message whom: classmates and the class's teachers, nobody else. */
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

        for (String id : new String[] {"a", "b", "c", "gone", "preview", "t1", "t2"}) {
            jdbc.update("insert into users (id, created_at, updated_at, tenant_id, full_name, email, status)"
                    + " values (?, now(), now(), 't', ?, ?, 'ACTIVE')", id, "Name " + id, id + "@x.test");
        }
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name) values ('school', now(), now(), 't', 'School')");
        classroom("9A1", "t1");
        classroom("9A2", null);
        jdbc.update("insert into class_teachers (id, created_at, updated_at, tenant_id, academic_class_id, teacher_user_id)"
                + " values ('ct', now(), now(), 't', '9A2', 't2')");
        LmsStudentIdentityLookup identities = mock(LmsStudentIdentityLookup.class);
        when(identities.byAuthUser(anyString(), anyString())).thenReturn(StudentIdentity.NONE);
        student(identities, "a", "9A1", "ACTIVE", false);
        student(identities, "b", "9A1", "ACTIVE", false);
        student(identities, "c", "9A2", "ACTIVE", false);
        student(identities, "gone", "9A1", "INACTIVE", false);
        student(identities, "preview", "9A1", "ACTIVE", true);
        policy = new ChatAccessPolicy(jdbc, identities);
    }

    private static void classroom(String id, String homeroom) {
        jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, status, homeroom_teacher_id)"
                + " values (?, now(), now(), 't', 'school', ?, 'ACTIVE', ?)", id, "Lớp " + id, homeroom);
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
    void onlyClassmatesAndClassTeachersMayMessageEachOther() {
        assertThat(policy.canDirect("t", "a", "b")).isTrue();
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
                new ChatContact("t1", "Name t1", "TEACHER", "9A1", "Lớp 9A1"));
        assertThat(policy.contacts("t", "t2"))
                .containsExactly(new ChatContact("c", "HS c", "STUDENT", "9A2", "Lớp 9A2"));
    }

    @Test
    void sharedClassAndClassTeachers() {
        assertThat(policy.sharedClassId("t", "t2", "c")).contains("9A2");
        assertThat(policy.sharedClassId("t", "a", "c")).isEmpty();
        assertThat(policy.homeroomTeacherIds("t", "9A1")).containsExactly("t1");
        assertThat(policy.homeroomTeacherIds("t", "9A2")).containsExactly("t2");
        assertThat(policy.homeroomTeacherIds("other", "9A1")).isEmpty();
    }
}
