package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.config.persistence.FlywayConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Clock;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The registry against Postgres, with a pool that does not auto-commit, like production. */
@Testcontainers(disabledWithoutDocker = true)
class ChatPresenceRegistryTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_presence")
            .withUsername("erg_owner")
            .withPassword("erg_owner");

    static HikariDataSource pool;
    static DataSourceTransactionManager transactions;
    static ChatPresenceRegistry registry;
    /** Sees only what was committed. */
    static JdbcTemplate committed;

    @BeforeAll
    static void migrate() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration/postgres")
                .configuration(FlywayConfig.SESSION_LEVEL_LOCK)
                .load()
                .migrate();
        pool = new HikariDataSource();
        pool.setJdbcUrl(postgres.getJdbcUrl());
        pool.setUsername(postgres.getUsername());
        pool.setPassword(postgres.getPassword());
        pool.setAutoCommit(false);
        transactions = new DataSourceTransactionManager(pool);
        registry = new ChatPresenceRegistry(new JdbcTemplate(pool), transactions, Clock.systemUTC());
        committed = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
    }

    @AfterAll
    static void close() {
        pool.close();
    }

    private static int seen(String userId) {
        return committed.queryForObject("select count(*) from chat_user_settings"
                + " where tenant_id = 't' and user_id = ? and last_seen_at is not null", Integer.class, userId);
    }

    @Test
    void lastSeenIsStoredOnLastLeaveWithoutTouchingHidden() {
        committed.update("insert into chat_user_settings (tenant_id, user_id, hide_presence) values ('t', 'c', true)");

        assertThat(registry.join("t", "c")).isTrue();
        assertThat(registry.join("t", "c")).isFalse();
        assertThat(registry.leave("t", "c")).isFalse();
        assertThat(registry.isOnline("t", "c")).isTrue();
        assertThat(seen("c")).isZero();
        assertThat(registry.leave("t", "c")).isTrue();
        assertThat(registry.isOnline("t", "c")).isFalse();

        var settings = registry.settings("t", List.of("c", "a"));
        assertThat(settings.get("c").hidden()).isTrue();
        assertThat(settings.get("c").lastSeenAt()).isNotNull();
        assertThat(settings.get("a")).isEqualTo(new ChatPresenceRegistry.Settings(false, null));
    }

    /** Logout closes the sockets from its afterCommit callback: the committed transaction is still bound there. */
    @Test
    void lastSeenIsCommittedWhenTheSocketClosesAfterALogoutCommit() {
        registry.join("t", "d");

        new TransactionTemplate(transactions).executeWithoutResult(status ->
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        registry.leave("t", "d");
                    }
                }));

        assertThat(seen("d")).isEqualTo(1);
    }
}
