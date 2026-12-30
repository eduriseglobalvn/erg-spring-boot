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

/** V274: the resting PET keeps its growth and is shown; a species whose PET was released comes back at level 1, hidden. */
@Testcontainers(disabledWithoutDocker = true)
class PetKeepAllMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_pet").withUsername("erg_owner").withPassword("erg_owner");

    @Test
    void everyCollectedSpeciesHasItsPetAfterTheMove() throws Exception {
        migrate("273");
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("set app.maintenance_mode = 'true'");
            statement.execute("insert into student_pet (tenant_id, student_id, hatched_at, species) values ('t', 'two', now(), 'sutu'), ('t', 'egg', null, null)");
            statement.execute("insert into student_pet_rest (tenant_id, student_id, species, name, growth) values ('t', 'two', 'soi', 'Mun', 120)");
            statement.execute("insert into student_pet_species (tenant_id, student_id, species) values ('t', 'two', 'sutu'), ('t', 'two', 'soi'), "
                    + "('t', 'two', 'cu'), ('t', 'egg', 'cu')");

            migrate("274");

            assertThat(rows(statement, "select student_id || ':' || species || ':' || coalesce(name, '-') || ':' || growth || ':' || shown "
                    + "from student_pet_kept order by 1"))
                    .containsExactly("egg:cu:-:0:false", "two:cu:-:0:false", "two:soi:Mun:120:true");
            assertThat(rows(statement, "select student_id || ':' || shown from student_pet order by 1")).containsExactly("egg:true", "two:true");
            assertThat(rows(statement, "select species from student_pet_rest")).containsExactly("soi"); // a rollback still finds it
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
