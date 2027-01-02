package com.erg.ergspringboot.authorization.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

/** «Tài khoản của chính mình»: a switch that is off is refused by the server, not only hidden on the screen. */
class OwnAccountSwitchesIntegrationTest extends AccessConsoleTestSupport {

    private static final String RENAME = "{\"full_name\":\"Ten Moi\"}";
    private static final String PASSWORDS = "{\"old_password\":\"wrong-one\",\"new_password\":\"Another#Pass22\"}";
    private static final String CHALLENGE = "{\"recoveryEmail\":\"someone@example.test\"}";

    private int status(HttpMethod method, String path, String token, String body) throws Exception {
        var builder = request(method, "/api/v1" + path).header("Authorization", "Bearer " + token);
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(builder).andReturn().getResponse().getStatus();
    }

    private String nameOf(String userId) {
        return jdbc.queryForObject("select full_name from users where id = ?", String.class, userId);
    }

    @Test
    void aStudentChangesNothingButTheirPasswordAndPicture() throws Exception {
        String student = user("erg", "lms", BusinessRoleCatalog.STUDENT);
        String token = token(student);

        assertThat(status(HttpMethod.PATCH, "/users/me", token, RENAME)).as("edit profile").isEqualTo(403);
        assertThat(status(HttpMethod.POST, "/users/me/onboarding", token, RENAME)).as("onboarding").isEqualTo(403);
        assertThat(status(HttpMethod.PUT, "/profiles/" + student, token, RENAME)).as("older profile route").isEqualTo(403);
        assertThat(status(HttpMethod.POST, "/users/me/recovery-email/challenges", token, CHALLENGE)).as("recovery e-mail").isEqualTo(403);
        assertThat(status(HttpMethod.GET, "/users/me/sessions", token, null)).as("device list").isEqualTo(403);
        assertThat(nameOf(student)).isEqualTo("Person " + student);

        // What the student portal needs: who am I, my picture, this session, my password.
        assertThat(status(HttpMethod.GET, "/users/me", token, null)).isEqualTo(200);
        assertThat(status(HttpMethod.GET, "/sessions/current", token, null)).isEqualTo(200);
        assertThat(mockMvc.perform(multipart("/api/v1/users/me/avatar").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus()).as("no file: a bad request, not a refusal").isEqualTo(400);
        assertThat(status(HttpMethod.PUT, "/users/me/password", token, PASSWORDS)).as("wrong old password").isNotIn(403, 200);
    }

    @Test
    void staffKeepEditingTheirOwnAccount() throws Exception {
        for (String role : new String[] {BusinessRoleCatalog.TEACHER, BusinessRoleCatalog.PDT, "role_super_admin"}) {
            String person = staff(role);
            String token = token(person);
            assertThat(status(HttpMethod.PATCH, "/users/me", token, RENAME)).as(role).isEqualTo(200);
            assertThat(nameOf(person)).isEqualTo("Ten Moi");
            assertThat(status(HttpMethod.GET, "/users/me/sessions", token, null)).as(role).isEqualTo(200);
            assertThat(status(HttpMethod.POST, "/users/me/recovery-email/challenges", token, CHALLENGE)).as(role).isNotEqualTo(403);
        }
    }

    @Test
    void aFirstLoginCanAlwaysBeFinished() throws Exception {
        String person = staff(null);
        commit(() -> jdbc.update("update users set must_change_password = true, recovery_email_verified = false where id = ?", person));
        String token = token(person);
        assertThat(status(HttpMethod.POST, "/users/me/recovery-email/challenges", token, CHALLENGE)).isNotEqualTo(403);
        assertThat(status(HttpMethod.PUT, "/users/me/password", token, PASSWORDS)).isNotEqualTo(403);
        assertThat(status(HttpMethod.PATCH, "/users/me", token, RENAME)).isEqualTo(403);
    }
}
