package com.erg.ergspringboot.authorization.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.users.CredentialHasher;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The access console's read API: who may read it, what it returns, and that proposed roles never reach the database. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
class AccessCatalogApiIntegrationTest {

    private static final String PASSWORD = "Access#Pass1";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CredentialHasher passwords;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void anAdminReadsTheCatalogAndEveryRoleAsSwitches() throws Exception {
        String admin = token(seedUser("role_super_admin"));

        mockMvc.perform(get("/api/v1/iam/catalog").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.products", hasSize(7)))
                .andExpect(jsonPath("$.data.products[0].code").value("LMS"))
                .andExpect(jsonPath("$.data.products[0].resources[0].actions[0].permissions").isArray())
                .andExpect(jsonPath("$.data.scopeTypes[1].label").value("Trung tâm"));

        mockMvc.perform(get("/api/v1/iam/roles").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(JobRoleCatalog.all().size())))
                .andExpect(jsonPath("$.data[0].id").value("role_super_admin"))
                .andExpect(jsonPath("$.data[0].kind").value("LOCKED"))
                .andExpect(jsonPath("$.data[?(@.status == 'PROPOSED')].position", hasItem("Quản lý trung tâm")));

        mockMvc.perform(get("/api/v1/iam/roles/" + JobRoleCatalog.CENTER_MANAGER)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role.status").value("PROPOSED"))
                .andExpect(jsonPath("$.data.role.scopeTypes[0]").value("CENTER"))
                .andExpect(jsonPath("$.data.products", hasSize(7)))
                .andExpect(jsonPath("$.data.products[0].resources[0].actions[0].enabled").isBoolean());

        mockMvc.perform(get("/api/v1/iam/roles/role_does_not_exist").header("Authorization", "Bearer " + admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void aDirectorReadsItButATeacherAndAnAnonymousCallerDoNot() throws Exception {
        String director = token(seedUser("role_director"));
        String teacher = token(seedUser("role_lms_teacher"));

        for (String path : new String[] {"/api/v1/iam/catalog", "/api/v1/iam/roles", "/api/v1/iam/roles/role_director"}) {
            mockMvc.perform(get(path).header("Authorization", "Bearer " + director)).andExpect(status().isOk());
            mockMvc.perform(get(path).header("Authorization", "Bearer " + teacher)).andExpect(status().isForbidden());
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void nothingUnderTheConsoleCanBeWrittenYet() throws Exception {
        String admin = token(seedUser("role_super_admin"));

        mockMvc.perform(post("/api/v1/iam/roles").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void proposedRolesAreNotWrittenToTheDatabase() {
        // BusinessRoleSynchronizer ran at start-up; a proposed role must not have become assignable.
        Integer rows = jdbc.queryForObject("select count(*) from roles where id like 'role_job_%'", Integer.class);

        org.assertj.core.api.Assertions.assertThat(rows).isZero();
    }

    private String token(String userId) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + userId + "@example.test\",\"password\":\"" + PASSWORD
                                + "\",\"deviceId\":\"web-" + userId + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    private String seedUser(String roleId) {
        String id = "iam_" + UUID.randomUUID().toString().substring(0, 12);
        String email = id + "@example.test";
        // The pool runs with auto-commit off, so seed rows inside a committed transaction.
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.update("""
                    insert into users (id, created_at, updated_at, username, email, password_hash, full_name, status,
                        provider, account_type, tenant_id, is_profile_completed, must_change_password,
                        recovery_email_verified, login_count)
                    values (?, now(), now(), ?, ?, ?, 'Access Console Account', 'ACTIVE', 'local', 'erg', 'erg',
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
