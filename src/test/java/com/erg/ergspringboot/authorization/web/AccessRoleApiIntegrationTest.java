package com.erg.ergspringboot.authorization.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.ResourceCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Roles over HTTP: a custom role from birth to deletion, and the switches of a built-in role reaching its holders. */
class AccessRoleApiIntegrationTest extends AccessConsoleTestSupport {

    private static final HttpMethod POST = HttpMethod.POST;
    private static final HttpMethod PUT = HttpMethod.PUT;
    private static final HttpMethod DELETE = HttpMethod.DELETE;

    @Test
    void aCustomRoleLivesFromCreationToDeletion() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);

        Answer created = call(POST, "/roles", admin, """
                {"label":"Trợ lý học vụ","description":"Xem lớp và điểm","basedOn":"role_lms_teacher",
                 "scopeTypes":["SCHOOL"],"actions":["lms.school:view","lms.class:view","lms.grade:view","platform.portal:admin"]}""");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String id = created.read("$.data.role.id");
        assertThat(id).startsWith("role_c_");
        assertThat(created.<String>read("$.data.role.kind")).isEqualTo("CUSTOM");
        assertThat(created.<Integer>read("$.data.role.enabledActions")).isEqualTo(4);
        assertThat(created.<String>read("$.data.role.basedOn")).isEqualTo("role_lms_teacher");
        assertThat(created.<Boolean>read("$.data.role.externalAllowed")).isTrue();
        assertThat(audited("ACCESS_ROLE_CREATED", id)).isEqualTo(1);
        assertThat(call(POST, "/roles", admin, "{\"label\":\"trợ lý HỌC VỤ\",\"scopeTypes\":[\"SCHOOL\"],\"actions\":[]}").code())
                .isEqualTo("ROLE_LABEL_TAKEN");
        assertThat(get("/roles?kind=CUSTOM&query=tro ly", admin).<List<String>>read("$.data[*].id")).contains(id);

        String school = unit("erg", "school", null);
        Answer grant = grant(admin, "USER", person, id, "SCHOOL", school, null);
        assertThat(grant.status()).as(grant.body()).isEqualTo(201);
        String holder = token(person);
        assertThat(permissionsOf(holder)).containsExactlyInAnyOrder("lms.school.read", "lms.class.read", "lms.grade.read", "admin.workspace.access");
        assertThat(call(DELETE, "/roles/" + id, admin, null).code()).isEqualTo("ROLE_IN_USE");

        Answer preview = call(POST, "/roles/" + id + "/preview", admin,
                "{\"actions\":[\"lms.school:view\",\"lms.class:view\",\"platform.portal:admin\",\"lms.student:view\"]}");
        assertThat(preview.<List<String>>read("$.data.added[*].ref")).containsExactly("lms.student:view");
        assertThat(preview.<List<String>>read("$.data.removed[*].ref")).containsExactly("lms.grade:view");
        assertThat(preview.<Integer>read("$.data.affectedUsers")).isEqualTo(1);
        assertThat(preview.<List<String>>read("$.data.screensGained")).containsExactly("Cổng quản trị: Người học");
        assertThat(preview.<List<String>>read("$.data.screensLost")).containsExactly("Cổng quản trị: Bảng điểm lớp");
        assertThat(permissionsOf(holder)).as("a preview writes nothing").contains("lms.grade.read");

        Answer updated = call(PUT, "/roles/" + id, admin,
                "{\"label\":\"Trợ lý\",\"actions\":[\"lms.school:view\",\"lms.class:view\",\"platform.portal:admin\",\"lms.student:view\"],\"version\":1}");
        assertThat(updated.<Integer>read("$.data.role.version")).isEqualTo(2);
        assertThat(updated.<String>read("$.data.role.label")).isEqualTo("Trợ lý");
        assertThat(updated.<List<String>>read("$.data.role.scopeTypes")).containsExactly("SCHOOL");
        assertThat(permissionsOf(holder)).containsExactlyInAnyOrder("lms.school.read", "lms.class.read", "lms.student.read", "admin.workspace.access");
        Answer stale = call(PUT, "/roles/" + id, admin, "{\"actions\":[],\"version\":1}");
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.code()).isEqualTo("ROLE_VERSION_CONFLICT");

        assertThat(call(DELETE, "/grants/" + grant.read("$.data.id") + "?reason=xong", admin, null).status()).isEqualTo(204);
        assertThat(permissionsOf(holder)).isEmpty();
        assertThat(call(DELETE, "/roles/" + id, admin, null).status()).isEqualTo(204);
        assertThat(get("/roles/" + id, admin).status()).isEqualTo(404);
        assertThat(audited("ACCESS_ROLE_DELETED", id)).isEqualTo(1);
    }

    @Test
    void switchesOfABuiltInRoleReachItsHoldersAndRestoreDefaultPutsThemBack() throws Exception {
        String admin = token(staff("role_super_admin"));
        String holder = token(staff(BusinessRoleCatalog.OPERATIONS));
        List<String> before = permissionsOf(holder);
        AccessRole operations = AccessRole.builtIn(JobRoleCatalog.find(BusinessRoleCatalog.OPERATIONS).orElseThrow());
        List<String> actions = new ArrayList<>(operations.actions());
        actions.remove("lms.grade:view");
        actions.add("lms.class:manage");
        long version = get("/roles/" + operations.id(), admin).<Number>read("$.data.role.version").longValue();

        Answer preview = call(POST, "/roles/" + operations.id() + "/preview", admin, body(actions, version));
        assertThat(preview.<List<String>>read("$.data.added[*].label")).containsExactly(ResourceCatalog.labelOf("lms.class:manage"))
                .allMatch(label -> label.contains(" · "));
        Answer changed = call(PUT, "/roles/" + operations.id(), admin, body(actions, version));
        assertThat(changed.status()).as(changed.body()).isEqualTo(200);
        try {
            assertThat(changed.<Integer>read("$.data.role.adjusted")).isEqualTo(2);
            assertThat(permissionsOf(holder)).contains("lms.class.manage").doesNotContain("lms.grade.read");
            assertThat(audited("ACCESS_ROLE_UPDATED", operations.id())).isPositive();
            String elsewhere = token(user("tenant-iam-b", "erg", BusinessRoleCatalog.OPERATIONS));
            assertThat(permissionsOf(elsewhere)).as("another tenant keeps the default").isEqualTo(before);
        } finally {
            Answer restored = call(POST, "/roles/" + operations.id() + "/restore-default", admin, null);
            assertThat(restored.<Integer>read("$.data.role.adjusted")).isZero();
            assertThat(restored.<Integer>read("$.data.role.version")).isEqualTo((int) version + 2);
        }
        assertThat(permissionsOf(holder)).isEqualTo(before);
        assertThat(audited("ACCESS_ROLE_RESTORED", operations.id())).isPositive();
    }

    /** The asset manager sees prices through an older wide name; switching prices off has to close the door too. */
    @Test
    void switchingPricesOffHidesThemFromWhoeverHeldTheOlderFinanceName() throws Exception {
        String admin = token(staff("role_super_admin"));
        String manager = token(staff(BusinessRoleCatalog.AMS_MANAGER));
        AccessRole role = AccessRole.builtIn(JobRoleCatalog.find(BusinessRoleCatalog.AMS_MANAGER).orElseThrow());
        List<String> actions = new ArrayList<>(role.actions());
        assertThat(actions).contains("ams.cost:view", "ams.depreciation:view").doesNotContain("ams.settings:manage");
        actions.removeAll(List.of("ams.cost:view", "ams.depreciation:view"));
        assertThat(assetStatus("/depreciation/2026-06", manager)).isEqualTo(200);
        long version = get("/roles/" + role.id(), admin).<Number>read("$.data.role.version").longValue();

        assertThat(call(PUT, "/roles/" + role.id(), admin, body(actions, version)).status()).isEqualTo(200);
        try {
            assertThat(permissionsOf(manager)).contains("ams.cost.edit", "ams.depreciation.close", "ams.asset.manage")
                    .doesNotContain("ams.finance", "ams.cost.read", "ams.depreciation.read");
            assertThat(assetStatus("/depreciation/2026-06", manager)).isEqualTo(403);
            assertThat(assetStatus("/assets", manager)).isEqualTo(200);
        } finally {
            call(POST, "/roles/" + role.id() + "/restore-default", admin, null);
        }
        assertThat(assetStatus("/depreciation/2026-06", manager)).isEqualTo(200);
    }

    private int assetStatus(String path, String token) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/ams" + path).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void lockedBuiltInAndUnknownThingsAreRefusedWithTheirCode() throws Exception {
        String admin = token(staff("role_super_admin"));

        assertThat(call(PUT, "/roles/role_super_admin", admin, "{\"actions\":[],\"version\":0}").code()).isEqualTo("ROLE_LOCKED");
        assertThat(call(POST, "/roles/role_super_admin/restore-default", admin, null).code()).isEqualTo("ROLE_LOCKED");
        assertThat(call(DELETE, "/roles/role_director", admin, null).code()).isEqualTo("ROLE_NOT_CUSTOM");
        assertThat(call(POST, "/roles", admin, "{\"label\":\"X\",\"scopeTypes\":[\"TENANT\"],\"actions\":[\"no.such:thing\"]}").code())
                .isEqualTo("UNKNOWN_ACTION");
        assertThat(call(POST, "/roles", admin, "{\"label\":\"quản lý ĐÀO TẠO\",\"scopeTypes\":[\"TENANT\"],\"actions\":[]}").code())
                .as("a job title is taken").isEqualTo("ROLE_LABEL_TAKEN");
        assertThat(call(POST, "/roles", admin, "{\"label\":\"X\",\"scopeTypes\":[\"PLANET\"],\"actions\":[]}").code())
                .isEqualTo("SCOPE_TYPE_INVALID");
        assertThat(call(PUT, "/roles/role_nope", admin, "{\"actions\":[],\"version\":0}").status()).isEqualTo(404);
    }

    @Test
    void editingRolesNeedsTheRightAndNeverReachesBeyondTheEditor() throws Exception {
        String admin = token(staff("role_super_admin"));
        String directorId = staff("role_director");
        String director = token(directorId);
        String body = "{\"label\":\"Của giám đốc\",\"scopeTypes\":[\"TENANT\"],\"actions\":[\"lms.grade:view\"]}";
        assertThat(call(POST, "/roles", director, body).status()).as("reads the console, does not edit it").isEqualTo(403);
        assertThat(call(POST, "/roles/role_director/preview", director, "{\"actions\":[]}").status()).isEqualTo(403);
        assertThat(jdbc.queryForObject("select (select count(*) from audit_outbox where payload::text like ?"
                + " and payload::text like '%DENIED%') + (select count(*) from audit_events where actor_id = ? and outcome = 'DENIED')",
                Integer.class, "%" + directorId + "%", directorId)).as("the refused attempts are on record").isPositive();

        Answer editorRole = call(POST, "/roles", admin, "{\"label\":\"Người sửa vai trò\",\"scopeTypes\":[\"TENANT\"],"
                + "\"actions\":[\"platform.role:view\",\"platform.role:manage\",\"lms.grade:view\"]}");
        String person = staff(null);
        grant(admin, "USER", person, editorRole.read("$.data.role.id"), "TENANT", null, null);
        String editor = token(person);

        assertThat(call(POST, "/roles", editor, "{\"label\":\"Vừa tầm\",\"scopeTypes\":[\"TENANT\"],\"actions\":[\"lms.grade:view\"]}")
                .status()).isEqualTo(201);
        Answer beyond = call(POST, "/roles", editor, "{\"label\":\"Quá tầm\",\"scopeTypes\":[\"TENANT\"],\"actions\":[\"lms.grade:write\"]}");
        assertThat(beyond.status()).isEqualTo(403);
        assertThat(beyond.code()).isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
    }

    @Test
    void aRoleIsChangedOnlyByWhoHoldsAllOfItInTheWholeTenant() throws Exception {
        String admin = token(staff("role_super_admin"));
        String editorActions = "\"platform.role:view\",\"platform.role:manage\",\"lms.grade:view\"";
        Answer wide = call(POST, "/roles", admin, "{\"label\":\"Sửa vai trò toàn công ty\",\"scopeTypes\":[\"TENANT\"],"
                + "\"actions\":[" + editorActions + "]}");
        String widePerson = staff(null);
        grant(admin, "USER", widePerson, wide.read("$.data.role.id"), "TENANT", null, null);
        String editor = token(widePerson);
        long version = get("/roles/role_director", admin).<Number>read("$.data.role.version").longValue();

        Answer stripped = call(PUT, "/roles/role_director", editor, body(List.of(), version));
        assertThat(stripped.code()).as("switching off what one does not hold").isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
        assertThat(call(POST, "/roles/role_director/restore-default", editor, null).code()).isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
        assertThat(get("/roles/role_director", admin).<Number>read("$.data.role.version").longValue()).isEqualTo(version);

        Answer narrow = call(POST, "/roles", admin, "{\"label\":\"Sửa vai trò một trường\",\"scopeTypes\":[\"SCHOOL\"],"
                + "\"actions\":[" + editorActions + "]}");
        String narrowRole = narrow.read("$.data.role.id");
        String school = unit("erg", "school", null);
        String narrowPerson = staff(null);
        grant(admin, "USER", narrowPerson, narrowRole, "SCHOOL", school, null);
        String schoolEditor = token(narrowPerson);
        assertThat(call(POST, "/roles", schoolEditor, "{\"label\":\"Từ một trường\",\"scopeTypes\":[\"SCHOOL\"],"
                + "\"actions\":[\"lms.grade:view\"]}").code()).as("a role is the same in every school").isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
        long own = narrow.<Number>read("$.data.role.version").longValue();
        assertThat(call(PUT, "/roles/" + narrowRole, schoolEditor, body(List.of("platform.role:view"), own)).code())
                .isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
    }

    @Test
    void aRoleHeldByAnOutsiderStaysViewOnly() throws Exception {
        String tenant = "tenant-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String admin = token(user(tenant, "erg", "role_super_admin"));
        AccessRole principal = AccessRole.builtIn(JobRoleCatalog.find("role_job_partner_principal").orElseThrow());
        List<String> actions = new ArrayList<>(principal.actions());
        actions.add("lms.grade:write");
        String school = unit(tenant, "school", null);
        String outsider = user(tenant, "external", null);
        Answer held = grant(admin, "USER", outsider, principal.id(), "SCHOOL", school, "\"expiresAt\":\"2099-01-01T00:00:00Z\"");
        assertThat(held.status()).as(held.body()).isEqualTo(201);
        long version = get("/roles/" + principal.id(), admin).<Number>read("$.data.role.version").longValue();

        Answer refused = call(PUT, "/roles/" + principal.id(), admin, body(actions, version));
        assertThat(refused.code()).isEqualTo("ROLE_HELD_BY_EXTERNAL");
        assertThat(permissionsOf(token(outsider))).doesNotContain("lms.grade.write");

        assertThat(call(DELETE, "/grants/" + held.read("$.data.id"), admin, null).status()).isEqualTo(204);
        Answer allowed = call(PUT, "/roles/" + principal.id(), admin, body(actions, version));
        try {
            assertThat(allowed.status()).as(allowed.body()).isEqualTo(200);
        } finally {
            call(POST, "/roles/" + principal.id() + "/restore-default", admin, null);
        }
    }

    @Test
    void aCustomRoleOfAnotherTenantDoesNotExistHere() throws Exception {
        String admin = token(staff("role_super_admin"));
        String otherAdmin = token(user("tenant-iam-b", "erg", "role_super_admin"));
        Answer created = call(POST, "/roles", otherAdmin, "{\"label\":\"Của bên kia\",\"scopeTypes\":[\"TENANT\"],\"actions\":[\"lms.class:view\"]}");
        String id = created.read("$.data.role.id");

        assertThat(get("/roles/" + id, admin).status()).isEqualTo(404);
        assertThat(get("/roles", admin).<List<String>>read("$.data[*].id")).doesNotContain(id);
        assertThat(call(DELETE, "/roles/" + id, admin, null).status()).isEqualTo(404);
        assertThat(grant(admin, "USER", staff(null), id, "TENANT", null, null).status()).isEqualTo(404);
    }

    private static String body(List<String> actions, long version) {
        return "{\"actions\":[" + actions.stream().map(ref -> '"' + ref + '"').collect(Collectors.joining(",")) + "],\"version\":" + version + "}";
    }
}
