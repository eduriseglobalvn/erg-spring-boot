package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V246 (erg-system#296): Kim cương moves to Lục bảo at the same division, then one step up. */
@Testcontainers(disabledWithoutDocker = true)
class RankEmeraldMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_rank").withUsername("erg_owner").withPassword("erg_owner");

    @Test
    void kimCuongMovesToLucBaoOneStepUp() throws Exception {
        migrate("245");
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("set app.maintenance_mode = 'true'");
            for (int division = 1; division <= 4; division++) {
                statement.execute("insert into student_rank (tenant_id, student_id, season_key, tier_key, division, lp, in_series, series_wins) "
                        + "values ('t', 's" + division + "', '2026-2027', 'kc', " + division + ", 900, " + (division == 1) + ", 1)");
            }
            statement.execute("insert into student_rank_move (id, tenant_id, student_id, season_key, kind, from_key, from_division, to_key, "
                    + "to_division, at) values ('m', 't', 's4', '2026-2027', 'PROMOTED', 'bk', 1, 'kc', 4, now())");
            statement.execute("insert into student_frame (tenant_id, student_id, tier_key, unlocked_at, school_year) "
                    + "values ('t', 's4', 'kc', date '2026-12-22', '2026-2027')");

            migrate("246");

            assertThat(rows(statement, "select student_id || ':' || tier_key || division || ':' || lp || ':' || in_series || series_wins "
                    + "from student_rank order by student_id"))
                    .containsExactly("s1:kc4:900:false0", "s2:lb1:900:false0", "s3:lb2:900:false0", "s4:lb3:900:false0");
            assertThat(rows(statement, "select student_id || ':' || reasons || ':' || tier_key || division from student_rank_lp_change order by 1"))
                    .containsExactly("s1:LB_ADDED:0:kc4", "s2:LB_ADDED:0:lb1", "s3:LB_ADDED:0:lb2", "s4:LB_ADDED:0:lb3");
            assertThat(rows(statement, "select from_key || from_division || '>' || to_key || to_division from student_rank_move"))
                    .containsExactly("bk1>lb3");
            assertThat(rows(statement, "select tier_key from student_frame order by 1")).containsExactly("kc", "lb");
        }
    }

    private static void migrate(String target) {
        Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres").configuration(FlywayConfig.SESSION_LEVEL_LOCK).target(target)
                .load().migrate();
    }

    private static List<String> rows(Statement statement, String sql) throws Exception {
        List<String> rows = new ArrayList<>();
        try (ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) rows.add(result.getString(1));
        }
        return rows;
    }
}
