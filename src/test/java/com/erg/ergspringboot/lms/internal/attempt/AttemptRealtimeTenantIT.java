package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** As the production role (erg_app): the owner reaches a running attempt on the socket and over HTTP, nobody else. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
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
    @Autowired MockMvc mockMvc;

    @Test
    void theOwnerOfARunningAttemptGetsItsTiming() throws Exception {
        // Foreign keys are off for these three rows only: the socket reads nothing else about them.
        owner("set session_replication_role = replica",
                "insert into lms_students (id, created_at, updated_at, tenant_id, auth_user_id, status)"
                        + " values ('stu-1', now(), now(), 'erg', 'user-1', 'active'),"
                        + " ('stu-2', now(), now(), 'erg', 'user-2', 'active') on conflict (id) do nothing",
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

    /** The clock's last look before handing in: long overdue, and reading it must change nothing. */
    @Test
    void theTimingReadGivesTheOwnerTheLaterDeadlineAndWritesNothing() throws Exception {
        owner("set session_replication_role = replica",
                "insert into lms_students (id, created_at, updated_at, tenant_id, auth_user_id, status)"
                        + " values ('stu-1', now(), now(), 'erg', 'user-1', 'active'),"
                        + " ('stu-2', now(), now(), 'erg', 'user-2', 'active') on conflict (id) do nothing",
                "insert into lms_assignments (id, created_at, updated_at, academic_class_id, tenant_id, status,"
                        + " max_duration_minutes) values ('asg-2', now(), now(), 'class-1', 'erg', 'active', 90)",
                "insert into lms_attempts (id, tenant_id, student_id, assignment_id, status, started_at, policy_snapshot)"
                        + " values ('att-2', 'erg', 'stu-1', 'asg-2', 'in_progress', '2020-01-01T00:00:00Z',"
                        + " '{\"durationMinutes\":60,\"deadlineAt\":\"2020-01-01T01:00:00Z\"}')");
        String before = rows();

        String body = mockMvc.perform(timing("att-2", "user-1", "erg"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.status").value("in_progress"))
                .andExpect(jsonPath("$.data.currentDurationMinutes").value(90))
                .andExpect(jsonPath("$.data.serverTime").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(OffsetDateTime.parse(JsonPath.<String>read(body, "$.data.deadlineAt")))
                .isEqualTo(OffsetDateTime.parse("2020-01-01T01:30:00Z"));

        for (var refused : List.of(timing("att-2", "user-2", "erg"), timing("att-2", "user-1", "other"),
                timing("no-such-attempt", "user-1", "erg"))) {
            mockMvc.perform(refused).andExpect(status().isNotFound());
        }
        assertThat(rows()).isEqualTo(before);
    }

    private static MockHttpServletRequestBuilder timing(String attemptId, String userId, String tenantId) {
        return get("/api/v1/lms/attempts/{attemptId}/timing", attemptId).header("X-Tenant-ID", tenantId)
                .header("X-User-ID", userId).header("X-Permissions", "lms.assignment.submit");
    }

    /** Every attempt and activity row as text: any write, a new attempt included, changes it. */
    private static String rows() throws Exception {
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword()); Statement sql = connection.createStatement();
                var result = sql.executeQuery("select coalesce((select string_agg(a::text, ';' order by a.id)"
                        + " from lms_attempts a), '') || coalesce((select string_agg(b::text, ';' order by b.attempt_id)"
                        + " from lms_attempt_activity b), '')")) {
            result.next();
            return result.getString(1);
        }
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
