package com.erg.ergspringboot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.auth.internal.credential.PasswordService;
import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The one-time code the website hands to ERG Exam: one use, one minute, only for the person who asked for it. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class AppCodeIntegrationTest {

    private static final String PASSWORD = "AppCode#Pass1";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordService passwords;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void aCodeSignsTheSamePersonInOnceAndLeavesTheWebSessionAlone() throws Exception {
        String user = seedStudent();
        String web = login(user);
        String code = issue(web);

        String body = exchange(code).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.data.user.id")).isEqualTo(user);
        String app = JsonPath.read(body, "$.data.accessToken");

        me(app).andExpect(status().isOk());
        me(web).andExpect(status().isOk());
        exchange(code).andExpect(status().isUnauthorized());
    }

    @Test
    void anExpiredReplacedOrUnknownCodeIsRefused() throws Exception {
        String user = seedStudent();
        String web = login(user);

        String expired = issue(web);
        inTransaction(() -> jdbc.update(
                "update auth_app_codes set expires_at = now() - interval '1 second' where user_id = ?", user));
        exchange(expired).andExpect(status().isUnauthorized());

        String replaced = issue(web);
        String latest = issue(web);
        exchange(replaced).andExpect(status().isUnauthorized());
        exchange(latest).andExpect(status().isOk());

        exchange("A".repeat(43)).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyASignedInPersonGetsACodeAndTheCodeIsStoredHashed() throws Exception {
        mockMvc.perform(post("/api/v1/auth/app-code")).andExpect(status().isUnauthorized());

        String code = issue(login(seedStudent()));
        assertThat(jdbc.queryForObject("select count(*) from auth_app_codes where code_hash = ?", Long.class, code)).isZero();
    }

    @Test
    void aDisabledAccountCannotUseItsCode() throws Exception {
        String user = seedStudent();
        String code = issue(login(user));
        inTransaction(() -> jdbc.update("update users set status = 'BLOCKED' where id = ?", user));
        exchange(code).andExpect(status().is4xxClientError());
    }

    @Test
    void aTeacherViewingAsAStudentCannotTakeTheStudentsSessionAway() throws Exception {
        String user = seedStudent();
        String web = login(user);
        inTransaction(() -> jdbc.update(
                "update user_sessions set device_id = 'staff-preview:usr_teacher' where user_id = ?", user));
        mockMvc.perform(post("/api/v1/auth/app-code").header("Authorization", "Bearer " + web))
                .andExpect(status().isForbidden());
    }

    private String issue(String token) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/app-code").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.data.code");
        assertThat(code).matches("[A-Za-z0-9_-]{20,128}");
        return code;
    }

    private ResultActions exchange(String code) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/app-code/exchange").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\",\"deviceId\":\"app-pc-1\",\"deviceName\":\"ERG Exam (Windows)\"}"));
    }

    private ResultActions me(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token));
    }

    private String login(String id) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + id + "@example.test\",\"password\":\"" + PASSWORD
                                + "\",\"deviceId\":\"web-1\",\"deviceName\":\"Chrome\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    private void inTransaction(Runnable work) {
        // The pool runs with auto-commit off.
        new TransactionTemplate(transactions).executeWithoutResult(status -> work.run());
    }

    private String seedStudent() {
        String id = "appcode_" + UUID.randomUUID().toString().substring(0, 12);
        String email = id + "@example.test";
        inTransaction(() -> {
            jdbc.update("""
                    insert into users (id, created_at, updated_at, username, email, password_hash, full_name, status,
                        provider, account_type, tenant_id, is_profile_completed, must_change_password,
                        recovery_email_verified, login_count)
                    values (?, now(), now(), ?, ?, ?, 'App Code Student', 'ACTIVE', 'local', 'student', 'erg',
                        true, false, false, 0)
                    """, id, email, email, passwords.hash(PASSWORD));
            jdbc.update("""
                    insert into user_role_assignments (id, user_id, role_id, tenant_id, scope_type, assigned_by)
                    values (?, ?, 'role_lms_student', 'erg', 'TENANT', 'usr_super_admin')
                    """, UUID.randomUUID().toString(), id);
        });
        return id;
    }
}
