package com.erg.ergspringboot.lms.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.persistence.projection.ClassOptionProjection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

/** "Gán lớp phụ trách" is a teaching-scope source of its own: no homeroom, homework or timetable needed. */
@ActiveProfiles("test")
@SpringBootTest
@Transactional
@EnabledIf("postgresFixtureAvailable")
class ClassTeacherScopePostgresTest {

    static boolean postgresFixtureAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private ClassroomRepository classrooms;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void anAssignedClassGivesTheTeacherTheSchoolAndTheClassInItsOwnTenantOnly() {
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name)"
                + " values ('ct-school', now(), now(), 'ct-t1', 'CT School'), ('ct-school-2', now(), now(), 'ct-t2', 'CT School 2')");
        jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, grade)"
                + " values ('ct-6a', now(), now(), 'ct-t1', 'ct-school', '6A', '6'),"
                + " ('ct-6b', now(), now(), 'ct-t1', 'ct-school', '6B', '6'),"
                + " ('ct-x', now(), now(), 'ct-t2', 'ct-school-2', '9X', '9')");
        assertThat(classrooms.findTeacherClassOptions("ct-t1", "ct-teacher")).isEmpty();
        assertThat(classrooms.findTeacherManagedSchoolIds("ct-t1", "ct-teacher")).isEmpty();

        jdbc.update("insert into class_teachers (id, created_at, updated_at, tenant_id, academic_class_id, teacher_user_id)"
                + " values ('ct-1', now(), now(), 'ct-t1', 'ct-6a', 'ct-teacher'),"
                + " ('ct-2', now(), now(), 'ct-t2', 'ct-x', 'ct-teacher')");

        assertThat(classrooms.findTeacherClassOptions("ct-t1", "ct-teacher"))
                .extracting(ClassOptionProjection::id).containsExactly("ct-6a");
        assertThat(classrooms.findTeacherManagedSchoolIds("ct-t1", "ct-teacher")).containsExactly("ct-school");
        assertThat(classrooms.findTeacherClassOptions("ct-t1", "ct-colleague")).isEmpty();
    }
}
