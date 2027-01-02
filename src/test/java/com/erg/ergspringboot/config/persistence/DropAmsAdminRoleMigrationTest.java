package com.erg.ergspringboot.config.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V279 never takes access away silently: it stops while anybody still holds the role, and runs once the grant is revoked. */
@Testcontainers(disabledWithoutDocker = true)
class DropAmsAdminRoleMigrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    private static Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK)
                .target(target)
                .load();
    }

    @Test
    void stopsWhileTheRoleIsHeldThenDropsItWithItsRevokedGrants() {
        flyway("278").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        jdbc.update("insert into users (id, tenant_id, email, full_name, status, created_at, updated_at)"
                + " values ('u-279', 'erg', 'u-279@example.test', 'Held', 'ACTIVE', now(), now())");
        jdbc.update("insert into iam_groups (id, tenant_id, name, created_by, updated_by) values ('g-279', 'erg', 'IT', 'u-279', 'u-279')");
        jdbc.update("insert into iam_group_grants (id, tenant_id, group_id, role_id, scope_type, granted_by)"
                + " values ('gg-279', 'erg', 'g-279', 'role_ams_admin', 'TENANT', 'u-279')");

        assertThatThrownBy(() -> flyway("279").migrate()).isInstanceOf(FlywayException.class)
                .hasMessageContaining("still granted 1 time(s)");
        assertThat(roles(jdbc)).isEqualTo(1);

        jdbc.update("update iam_group_grants set revoked_at = now() where id = 'gg-279'");
        jdbc.update("insert into user_roles (user_id, role_id) values ('u-279', 'role_ams_admin')");
        assertThatThrownBy(() -> flyway("279").migrate()).isInstanceOf(FlywayException.class);

        jdbc.update("delete from user_roles where user_id = 'u-279'");
        flyway("279").migrate();
        assertThat(roles(jdbc)).isZero();
    }

    private static int roles(JdbcTemplate jdbc) {
        return jdbc.queryForObject("select count(*) from roles where id = 'role_ams_admin'", Integer.class);
    }
}
