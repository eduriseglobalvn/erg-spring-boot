package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V246: chat tables are tenant protected and one DIRECT conversation exists per pair per tenant. */
@Testcontainers(disabledWithoutDocker = true)
class ChatMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_chat")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    @Test
    void migrationCreatesChatTablesWithRls() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK)
                .load()
                .migrate();
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));

        for (String table : List.of("chat_conversations", "chat_participants", "chat_messages",
                "chat_message_reactions", "chat_message_reports", "chat_user_settings",
                "chat_media_grants")) {
            assertThat(jdbc.queryForList("select relrowsecurity from pg_class where relname = ?", Boolean.class, table))
                    .as(table).containsExactly(true);
        }

        String insert = "insert into chat_conversations (tenant_id, id, kind, direct_key, created_by)"
                + " values (?, ?, 'DIRECT', 'a:b', 'a')";
        jdbc.update(insert, "t1", "c1");
        assertThatThrownBy(() -> jdbc.update(insert, "t1", "c2")).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update(insert, "t2", "c3")).isEqualTo(1);
    }
}
