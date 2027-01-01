package com.erg.ergspringboot.authorization.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.users.CredentialHasher;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Seeds accounts and places and calls the console over HTTP, for the access-console integration tests. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
abstract class AccessConsoleTestSupport {

    static final String PASSWORD = "Access#Pass1";
    private static final AtomicInteger ADDRESS = new AtomicInteger();

    /** One answer: status and body, so a test states both in one line. */
    record Answer(int status, String body) {

        <T> T read(String path) {
            return JsonPath.read(body, path);
        }

        String code() {
            return read("$.errors").toString();
        }
    }

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired CredentialHasher passwords;
    @Autowired PlatformTransactionManager transactions;

    Answer call(HttpMethod method, String path, String token, String body) throws Exception {
        var builder = request(method, "/api/v1/iam" + path).header("Authorization", "Bearer " + token);
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(body);
        var response = mockMvc.perform(builder).andReturn().getResponse();
        return new Answer(response.getStatus(), response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    Answer get(String path, String token) throws Exception {
        return call(HttpMethod.GET, path, token, null);
    }

    Answer grant(String token, String principalType, String principalId, String roleId, String scopeType, String scopeId,
            String extra) throws Exception {
        return call(HttpMethod.POST, "/grants", token, "{\"principalType\":\"" + principalType + "\",\"principalId\":\""
                + principalId + "\",\"roleId\":\"" + roleId + "\",\"scopeType\":\"" + scopeType + "\""
                + (scopeId == null ? "" : ",\"scopeId\":\"" + scopeId + "\"") + (extra == null ? "" : "," + extra) + "}");
    }

    /** {@code document}: one operation named Probe, with ' for the quotes inside it. */
    String graphql(String document, String token) throws Exception {
        var result = mockMvc.perform(post("/api/v1/graphql").contentType(MediaType.APPLICATION_JSON)
                .content("{\"operationName\":\"Probe\",\"query\":\"" + document.replace("'", "\\\"") + "\"}")
                .header("Authorization", "Bearer " + token)).andReturn();
        if (result.getRequest().isAsyncStarted()) result = mockMvc.perform(asyncDispatch(result)).andReturn();
        return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    List<String> permissionsOf(String token) throws Exception {
        return get("/me/access", token).read("$.data.permissions");
    }

    String token(String userId) throws Exception {
        String address = "10.77." + ADDRESS.incrementAndGet() / 250 + "." + ADDRESS.get() % 250;
        var response = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })
                .content("{\"identifier\":\"" + userId + "@example.test\",\"password\":\"" + PASSWORD + "\",\"deviceId\":\"web-"
                        + userId + "\"}")).andReturn().getResponse();
        if (response.getStatus() != 200) throw new AssertionError("login " + response.getStatus() + " " + response.getContentAsString());
        return JsonPath.read(response.getContentAsString(), "$.data.accessToken");
    }

    String user(String tenant, String accountType, String roleId) {
        String id = "iam_" + UUID.randomUUID().toString().substring(0, 12);
        commit(() -> {
            jdbc.update("""
                    insert into users (id, created_at, updated_at, username, email, password_hash, full_name, status,
                        provider, account_type, tenant_id, is_profile_completed, must_change_password,
                        recovery_email_verified, login_count)
                    values (?, now(), now(), ?, ?, ?, ?, 'ACTIVE', 'local', ?, ?, true, false, true, 0)
                    """, id, id + "@example.test", id + "@example.test", passwords.hash(PASSWORD), "Person " + id, accountType, tenant);
            if (roleId != null) assign(id, tenant, roleId, "TENANT", null);
        });
        return id;
    }

    String staff(String roleId) {
        return user("erg", "erg", roleId);
    }

    void assign(String userId, String tenant, String roleId, String scopeType, String scopeId) {
        jdbc.update("insert into user_role_assignments (id, user_id, role_id, tenant_id, scope_type, scope_id, assigned_by)"
                + " values (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID().toString(), userId, roleId, tenant, scopeType, scopeId, userId);
    }

    String unit(String tenant, String type, String parentId) {
        String id = "unit_" + UUID.randomUUID().toString().substring(0, 12);
        commit(() -> jdbc.update("insert into education_units (id, created_at, updated_at, name, slug, type, parent_id, status,"
                + " tenant_id, version) values (?, now(), now(), ?, ?, ?, ?, 'ACTIVE', ?, 0)", id, "Unit " + id, id, type, parentId, tenant));
        return id;
    }

    String classroom(String tenant, String schoolId) {
        String id = "class_" + UUID.randomUUID().toString().substring(0, 12);
        commit(() -> jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, status,"
                + " record_version, leaderboard_enabled) values (?, now(), now(), ?, ?, ?, 'ACTIVE', 0, true)", id, tenant, schoolId, "Lop " + id));
        return id;
    }

    void commit(Runnable work) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> work.run());
    }

    int audited(String action, String resourceId) {
        Integer count = jdbc.queryForObject("select count(*) from audit_events where action = ? and resource_id = ?"
                + " and jsonb_exists(details, 'before') and jsonb_exists(details, 'after')", Integer.class, action, resourceId);
        return count == null ? 0 : count;
    }
}
