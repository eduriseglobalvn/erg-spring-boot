package com.erg.ergspringboot.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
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

/** Issue 213: an admin lifts a teacher's wrong-password lockout; the password and open sessions stay as they are. */
@ActiveProfiles("test")
// The default (20 wrong in 5 minutes, #282) cannot be reached through HTTP here: the 10 logins/minute limiter answers 429 first.
@SpringBootTest(properties = "erg.auth.max-failed-login=5")
@AutoConfigureMockMvc
class StaffLoginUnlockIntegrationTest {

    private static final String PASSWORD = "Unlock#Pass1";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CredentialHasher passwords;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void anAdminUnlocksATeacherWhoSignsInAgainWithTheSamePassword() throws Exception {
        String admin = token(seedUser("role_super_admin"));
        String teacher = seedUser("role_lms_teacher");
        String openSession = token(teacher);
        String path = "/api/v1/admin/users/" + teacher;

        detail(path, admin).andExpect(jsonPath("$.data.loginLockedUntil").isEmpty());
        for (int i = 0; i < 5; i++) login(teacher, "wrong").andExpect(status().isUnauthorized());
        // #214: from here the answer names the lock and how long it lasts, for the right password too.
        login(teacher, PASSWORD).andExpect(status().isLocked())
                .andExpect(jsonPath("$.errors").value("ACCOUNT_TEMPORARILY_LOCKED"))
                .andExpect(header().exists("Retry-After"));
        detail(path, admin).andExpect(jsonPath("$.data.loginLockedUntil").isNotEmpty());

        // Neither the teacher nor an anonymous caller can lift the lock.
        mockMvc.perform(post(path + "/unlock-login").header("Authorization", "Bearer " + openSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(path + "/unlock-login")).andExpect(status().isUnauthorized());

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post(path + "/unlock-login").header("Authorization", "Bearer " + admin))
                    .andExpect(status().isOk());
        }

        detail(path, admin).andExpect(jsonPath("$.data.loginLockedUntil").isEmpty());
        login(teacher, PASSWORD).andExpect(status().isOk());
        Integer audits = new TransactionTemplate(transactions).execute(s -> jdbc.queryForObject(
                "select count(*) from user_activities where action = 'EMPLOYEE_LOGIN_UNLOCKED' and target_user_id = ?",
                Integer.class, teacher));
        assertThat(audits).as("the second, needless unlock is not audited").isEqualTo(1);
        Integer revoked = new TransactionTemplate(transactions).execute(s -> jdbc.queryForObject(
                "select count(*) from user_sessions where user_id = ? and revoked_at is not null", Integer.class, teacher));
        assertThat(revoked).as("sessions stay open").isZero();

        // The lockout marker is not a sign-in: the log keeps the 6 refused logins and the unlock, nothing else failed.
        for (String scope : new String[] {"&userId=" + teacher, ""}) {
            String feed = mockMvc.perform(get("/api/v1/admin/users/security-feed?limit=100" + scope)
                            .header("Authorization", "Bearer " + admin))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            String mine = "$.data.items[?(@.userId=='" + teacher + "' && ";
            assertThat(JsonPath.<List<String>>read(feed, mine + "@.eventType=='LOGIN_FAILURE')].result"))
                    .hasSize(6).containsOnly("FAILED");
            assertThat(JsonPath.<List<String>>read(feed, mine + "@.eventType=='EMPLOYEE_LOGIN_UNLOCKED')].result"))
                    .hasSize(1);
        }
    }

    private ResultActions detail(String path, String token) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    private ResultActions login(String userId, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"" + userId + "@example.test\",\"password\":\"" + password
                        + "\",\"deviceId\":\"web-" + userId + "\"}"));
    }

    private String token(String userId) throws Exception {
        return JsonPath.read(login(userId, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.accessToken");
    }

    private String seedUser(String roleId) {
        String id = "unlock_" + UUID.randomUUID().toString().substring(0, 12);
        String email = id + "@example.test";
        // The pool runs with auto-commit off, so seed rows inside a committed transaction.
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.update("""
                    insert into users (id, created_at, updated_at, username, email, password_hash, full_name, status,
                        provider, account_type, tenant_id, is_profile_completed, must_change_password,
                        recovery_email_verified, login_count)
                    values (?, now(), now(), ?, ?, ?, 'Unlock Account', 'ACTIVE', 'local', 'erg', 'erg',
                        true, false, true, 0)
                    """, id, email, email, passwords.hash(PASSWORD));
            jdbc.update("""
                    insert into user_role_assignments (id, user_id, role_id, tenant_id, scope_type, assigned_by)
                    values (?, ?, ?, 'erg', 'TENANT', 'usr_super_admin')
                    """, UUID.randomUUID().toString(), id, roleId);
        });
        return id;
    }
}
