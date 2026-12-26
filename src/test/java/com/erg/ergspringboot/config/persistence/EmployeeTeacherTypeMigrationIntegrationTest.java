package com.erg.ergspringboot.config.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V259 (erg-system#555): every profile that already exists becomes a regular teacher. */
@Testcontainers(disabledWithoutDocker = true)
class EmployeeTeacherTypeMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_teacher_type").withUsername("erg_owner").withPassword("erg_owner");

    @Test
    void existingProfilesBecomeRegularAndOtherValuesAreRefused() throws Exception {
        migrate("258");
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("set app.maintenance_mode = 'true'");
            statement.execute("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                    + " values ('u', 't', 'u@example.test', 'GV', 'active', now(), now())");
            statement.execute("insert into employee_profiles (id, tenant_id, user_id, employee_code) values ('p', 't', 'u', 'GV-1')");

            migrate("259");

            try (ResultSet result = statement.executeQuery("select teacher_type from employee_profiles where id = 'p'")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getString(1)).isEqualTo("REGULAR");
            }
            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> statement.execute("update employee_profiles set teacher_type = 'PART_TIME' where id = 'p'"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("teacher_type");
        }
    }

    private static void migrate(String target) {
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres").configuration(FlywayConfig.SESSION_LEVEL_LOCK).target(target)
                .load().migrate();
    }
}
