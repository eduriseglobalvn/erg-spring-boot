package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The socket thread carries no tenant: as the production role (erg_app) the row policy must still show the attempt. */
@ActiveProfiles("test")
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class AttemptRealtimeTenantIT {

    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("erg_socket").withUsername("erg_owner").withPassword("erg_owner");

    @DynamicPropertySource
    static void runAsTheRuntimeRole(DynamicPropertyRegistry registry) throws Exception {
        postgres.start();
        owner("create role erg_app login password 'socket_test_only' nosuperuser nobypassrls");
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "erg_app");
        registry.add("spring.datasource.password", () -> "socket_test_only");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
    }

    @Autowired AttemptRealtimeChannel channel;

    @Test
    void theOwnerOfARunningAttemptGetsItsTiming() throws Exception {
        // Foreign keys are off for these three rows only: the socket reads nothing else about them.
        owner("set session_replication_role = replica",
                "insert into lms_students (id, created_at, updated_at, tenant_id, auth_user_id, status)"
                        + " values ('stu-1', now(), now(), 'erg', 'user-1', 'active'),"
                        + " ('stu-2', now(), now(), 'erg', 'user-2', 'active')",
                "insert into lms_assignments (id, created_at, updated_at, academic_class_id, tenant_id, status)"
                        + " values ('asg-1', now(), now(), 'class-1', 'erg', 'active')",
                "insert into lms_attempts (id, tenant_id, student_id, assignment_id, status, started_at)"
                        + " values ('att-1', 'erg', 'stu-1', 'asg-1', 'in_progress', now())");
        List<String> frames = new ArrayList<>();
        RealtimeSink sink = new RealtimeSink() {
            @Override public void send(String frame) { frames.add(frame); }
            @Override public void close() { }
        };

        channel.subscribe(student("user-1", "erg"), "att-1", null, sink);

        assertThat(frames).singleElement().asString().contains("\"type\":\"timing\"");

        // Nobody else: a classmate, and the same user id signed in under another tenant.
        for (RealtimeChannel.Caller stranger : List.of(student("user-2", "erg"), student("user-1", "other"))) {
            assertThatThrownBy(() -> channel.subscribe(stranger, "att-1", null, sink))
                    .isInstanceOf(RealtimeRejection.class);
        }
        assertThat(frames).hasSize(1);
    }

    private static RealtimeChannel.Caller student(String userId, String tenantId) {
        return new RealtimeChannel.Caller(ErgPrincipal.authenticated(userId, "session-" + userId, tenantId, List.of(),
                List.of(), List.of(), List.of("elearning"), null, null, Map.of()), null);
    }

    private static void owner(String... statements) throws Exception {
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword()); Statement sql = connection.createStatement()) {
            for (String statement : statements) sql.execute(statement);
        }
    }
}
