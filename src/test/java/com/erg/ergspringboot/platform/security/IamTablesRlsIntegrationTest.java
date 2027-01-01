package com.erg.ergspringboot.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/** PostgreSQL proof that every access-control table hides a tenant's rows from another tenant, as the runtime role sees it. */
@ActiveProfiles("test")
@SpringBootTest
@Transactional
class IamTablesRlsIntegrationTest {

    private static final String RUNTIME_ROLE = "erg_rls_iam";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired private EntityManager entityManager;

    @Test
    void anotherTenantSeesNoneOfTheRowsAndCannotWriteOne() {
        entityManager.unwrap(Session.class).doWork(connection -> {
            TenantGucApplier.apply(connection, TenantContext.maintenance());
            execute(connection, "insert into users (id, created_at, updated_at, email, tenant_id, status) "
                    + "values ('rls-iam-user', now(), now(), 'rls-iam-user@example.test', 'tenant-a', 'ACTIVE')");
            execute(connection, "insert into user_role_assignments (id, user_id, role_id, tenant_id, scope_type, assigned_by) "
                    + "values ('rls-iam-grant', 'rls-iam-user', 'role_director', 'tenant-a', 'TENANT', 'rls-iam-user')");
            Map<String, String> inserts = inserts("tenant-a", "a");
            for (String sql : inserts.values()) execute(connection, sql);

            execute(connection, "create role " + RUNTIME_ROLE + " nologin");
            for (String table : inserts.keySet()) {
                execute(connection, "grant select, insert, update, delete on " + table + " to " + RUNTIME_ROLE);
            }
            execute(connection, "set local role " + RUNTIME_ROLE);

            for (String table : inserts.keySet()) {
                TenantGucApplier.apply(connection, TenantContext.of("tenant-a", "user-a", "admin"));
                assertThat(count(connection, table)).as(table + " for its own tenant").isEqualTo(1);
                TenantGucApplier.apply(connection, TenantContext.of("tenant-b", "user-b", "admin"));
                assertThat(count(connection, table)).as(table + " for another tenant").isZero();
                assertThat(update(connection, "delete from " + table)).as(table + " deleted by another tenant").isZero();
            }
            for (String sql : List.copyOf(inserts("tenant-a", "x").values())) {
                execute(connection, "savepoint cross_tenant");
                assertThatThrownBy(() -> execute(connection, sql)).isInstanceOf(SQLException.class)
                        .hasMessageContaining("row-level security");
                execute(connection, "rollback to savepoint cross_tenant");
            }
        });
    }

    private static Map<String, String> inserts(String tenant, String key) {
        Map<String, String> sql = new LinkedHashMap<>();
        sql.put("iam_role_profiles", "insert into iam_role_profiles (id, tenant_id, role_id, kind, created_by, updated_by) "
                + "values ('p-" + key + "', '" + tenant + "', 'role_director', 'BUILT_IN', 'x', 'x')");
        sql.put("iam_role_adjustments", "insert into iam_role_adjustments (id, tenant_id, role_id, permission, effect, updated_by) "
                + "values ('a-" + key + "', '" + tenant + "', 'role_director', 'ams.read', 'REVOKE', 'x')");
        sql.put("iam_groups", "insert into iam_groups (id, tenant_id, name, created_by, updated_by) "
                + "values ('g-" + key + "', '" + tenant + "', 'Group " + key + "', 'x', 'x')");
        sql.put("iam_group_members", "insert into iam_group_members (id, tenant_id, group_id, user_id, added_by) "
                + "values ('m-" + key + "', '" + tenant + "', 'g-a', 'rls-iam-user', 'x')");
        sql.put("iam_group_grants", "insert into iam_group_grants (id, tenant_id, group_id, role_id, scope_type, granted_by) "
                + "values ('gg-" + key + "', '" + tenant + "', 'g-a', 'role_director', 'TENANT', 'x')");
        sql.put("iam_grant_notes", "insert into iam_grant_notes (id, tenant_id, assignment_id, reason) "
                + "values ('n-" + key + "', '" + tenant + "', 'rls-iam-grant', 'reason')");
        return sql;
    }

    private static long count(Connection connection, String table) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("select count(*) from " + table);
                ResultSet rows = statement.executeQuery()) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        update(connection, sql);
    }

    private static int update(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            return statement.executeUpdate();
        }
    }
}
