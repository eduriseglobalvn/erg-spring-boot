package com.erg.ergspringboot.authorization.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.BusinessRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog;
import com.erg.ergspringboot.platform.security.AccessScopeAssembler;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.platform.security.ErgPrincipalService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

/** Grants, groups and the questions about them over HTTP, against a real PostgreSQL. */
class AccessGrantApiIntegrationTest extends AccessConsoleTestSupport {

    private static final HttpMethod POST = HttpMethod.POST;
    private static final HttpMethod PATCH = HttpMethod.PATCH;
    private static final HttpMethod DELETE = HttpMethod.DELETE;
    private static final String PARTNER = JobRoleCatalog.PARTNER_PRINCIPAL;

    @Autowired private ErgPrincipalService principals;

    @Test
    void aPartnerPrincipalManagesTheirOwnSchoolAlone() throws Exception {
        String admin = token(staff("role_super_admin"));
        String center = unit("erg", "center", null);
        String schoolA = unit("erg", "school", center);
        unit("erg", "school", center);
        String person = user("erg", "external", null);

        assertThat(grant(admin, "USER", person, PARTNER, "TENANT", null, expiry(30)).code()).isEqualTo("SCOPE_NOT_ALLOWED_FOR_ROLE");
        assertThat(grant(admin, "USER", person, PARTNER, "SCHOOL", schoolA, null).code()).isEqualTo("EXPIRY_REQUIRED_FOR_EXTERNAL");
        Answer granted = grant(admin, "USER", person, PARTNER, "SCHOOL", schoolA, expiry(30) + ",\"reason\":\"Năm học mới\"");
        assertThat(granted.status()).as(granted.body()).isEqualTo(201);
        assertThat(granted.<String>read("$.data.scopeLabel")).isEqualTo("Unit " + schoolA);
        assertThat(granted.<String>read("$.data.reason")).isEqualTo("Năm học mới");
        assertThat(audited("ACCESS_GRANT_CREATED", granted.read("$.data.id"))).isEqualTo(1);

        String token = token(person);
        ErgPrincipal principal = principals.fromBearerToken(token).orElseThrow();
        assertThat(AccessScopeAssembler.values(principal, AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS)).containsExactly(schoolA);
        assertThat(AccessScopeAssembler.values(principal, AccessScopeAssembler.MANAGED_CLASS_IDS)).isEmpty();
        assertThat(principal.permissions()).containsExactlyInAnyOrderElementsOf(
                JobRoleCatalog.find(PARTNER).orElseThrow().role().permissions());
        assertThat(get("/members", token).status()).as("no access console for a partner").isEqualTo(403);
        assertThat(get("/me/access", token).<List<String>>read("$.data.screens")).contains("admin.class_scores").doesNotContain("admin.employees");

        assertThat(call(PATCH, "/grants/" + granted.read("$.data.id"), admin, "{\"expiresAt\":null}").code())
                .isEqualTo("EXPIRY_REQUIRED_FOR_EXTERNAL");
        assertThat(get("/members?external=true&size=100", admin).<List<String>>read("$.data.items[*].userId")).contains(person);
    }

    @Test
    void aRoleCountsOnlyWhereItWasGiven() throws Exception {
        String admin = token(staff("role_super_admin"));
        String schoolA = unit("erg", "school", null);
        String schoolB = unit("erg", "school", null);
        String person = staff(null);
        assertThat(grant(admin, "USER", person, JobRoleCatalog.CENTER_MANAGER, "SCHOOL", schoolA, null).status()).isEqualTo(201);
        assertThat(grant(admin, "USER", person, PARTNER, "SCHOOL", schoolB, null).status()).isEqualTo(201);

        // The account reaches both schools, but the manager's rights were given at A only: holding a view-only role at B
        // must not let them hand out roles there.
        assertThat(units(person)).containsExactlyInAnyOrder(schoolA, schoolB);
        String manager = token(person);
        assertThat(grant(manager, "USER", staff(null), JobRoleCatalog.CENTER_MANAGER, "SCHOOL", schoolA, null).status()).isEqualTo(201);
        assertThat(grant(manager, "USER", staff(null), JobRoleCatalog.CENTER_MANAGER, "SCHOOL", schoolB, null).code())
                .isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
    }

    @Test
    void teachersAndStudentsAreNamedOneByOneNotThroughAGroup() throws Exception {
        String admin = token(staff("role_super_admin"));
        String school = unit("erg", "school", null);
        String group = group(admin, "Nhóm thử " + java.util.UUID.randomUUID());
        assertThat(grant(admin, "GROUP", group, BusinessRoleCatalog.TEACHER, "SCHOOL", school, null).code())
                .isEqualTo("ROLE_NOT_FOR_GROUPS");
        assertThat(grant(admin, "GROUP", group, JobRoleCatalog.CENTER_MANAGER, "SCHOOL", school, null).status()).isEqualTo(201);
    }

    @Test
    void aConsoleRoleOnACenterReachesItsSchools() throws Exception {
        String admin = token(staff("role_super_admin"));
        String center = unit("erg", "center", null);
        String schoolA = unit("erg", "school", center);
        String schoolB = unit("erg", "school", center);
        String person = staff(null);
        assertThat(grant(admin, "USER", person, JobRoleCatalog.CENTER_MANAGER, "CENTER", center, null).status()).isEqualTo(201);

        ErgPrincipal principal = principals.fromBearerToken(token(person)).orElseThrow();
        assertThat(AccessScopeAssembler.values(principal, AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS))
                .containsExactlyInAnyOrder(center, schoolA, schoolB);

        String manager = token(person);
        String elsewhere = unit("erg", "school", null);
        assertThat(grant(manager, "USER", staff(null), JobRoleCatalog.CENTER_MANAGER, "SCHOOL", schoolA, null).status()).isEqualTo(201);
        assertThat(grant(manager, "USER", staff(null), JobRoleCatalog.CENTER_MANAGER, "SCHOOL", elsewhere, null).code())
                .isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
    }

    @Test
    void aTenantWideConsoleRoleReachesEverySchoolUnlessAnOlderRoleIsNarrower() throws Exception {
        String admin = token(staff("role_super_admin"));
        String accountant = staff(null);
        String teacherToo = staff(BusinessRoleCatalog.TEACHER);
        for (String person : List.of(accountant, teacherToo)) {
            assertThat(grant(admin, "USER", person, JobRoleCatalog.ACCOUNTANT, "TENANT", null, null).status()).isEqualTo(201);
        }

        assertThat(units(accountant)).containsExactly("*");
        assertThat(units(teacherToo)).as("a teacher does not become a teacher of every school").isEmpty();
    }

    @Test
    void scopesAreCheckedAgainstTheTenantsOwnUnits() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);
        String school = unit("erg", "school", null);
        String foreign = unit("tenant-iam-b", "school", null);
        String classId = classroom("erg", school);

        assertThat(grant(admin, "USER", person, PARTNER, "SCHOOL", foreign, null).code()).isEqualTo("SCOPE_NOT_FOUND");
        assertThat(grant(admin, "USER", person, PARTNER, "SCHOOL", null, null).code()).isEqualTo("SCOPE_NOT_FOUND");
        assertThat(grant(admin, "USER", person, JobRoleCatalog.CENTER_MANAGER, "CENTER", school, null).code()).isEqualTo("SCOPE_NOT_FOUND");
        assertThat(grant(admin, "USER", person, PARTNER, "GALAXY", school, null).code()).isEqualTo("SCOPE_TYPE_INVALID");
        assertThat(grant(admin, "USER", person, BusinessRoleCatalog.TEACHER, "CLASS", classId, null).status()).isEqualTo(201);
        assertThat(grant(admin, "USER", person, BusinessRoleCatalog.TEACHER, "CLASS", classId, null).code()).isEqualTo("DUPLICATE_GRANT");
        assertThat(grant(admin, "USER", person, PARTNER, "SCHOOL", school, "\"expiresAt\":\"2020-01-01T00:00:00Z\"").code())
                .isEqualTo("EXPIRY_IN_PAST");

        assertThat(get("/scopes?type=SCHOOL&query=" + school, admin).<List<String>>read("$.data[*].id")).containsExactly(school);
        assertThat(get("/scopes?type=SCHOOL&query=" + foreign, admin).<List<String>>read("$.data[*].id")).isEmpty();
        assertThat(get("/scopes?type=CLASS&parentId=" + school, admin).<List<String>>read("$.data[*].parentLabel")).containsExactly("Unit " + school);
    }

    @Test
    void anOutsiderGetsAnEditingRoleOnlyWhenAnAdminConfirms() throws Exception {
        String admin = token(staff("role_super_admin"));
        String operator = token(staff(BusinessRoleCatalog.PDT));
        String outsider = user("erg", "external", null);
        String school = unit("erg", "school", null);

        assertThat(grant(admin, "USER", outsider, BusinessRoleCatalog.TEACHER, "SCHOOL", school, expiry(10)).code())
                .isEqualTo("WRITE_ROLE_FOR_EXTERNAL");
        assertThat(grant(operator, "USER", outsider, BusinessRoleCatalog.TEACHER, "SCHOOL", school, expiry(10) + ",\"confirmExternalWrite\":true").code())
                .as("only a holder of * may confirm").isEqualTo("WRITE_ROLE_FOR_EXTERNAL");
        assertThat(grant(admin, "USER", outsider, BusinessRoleCatalog.TEACHER, "SCHOOL", school, expiry(10) + ",\"confirmExternalWrite\":true").status())
                .isEqualTo(201);
    }

    @Test
    void nobodyGivesMoreThanTheyHoldNorToThemselves() throws Exception {
        String operatorId = staff(BusinessRoleCatalog.PDT);
        String operator = token(operatorId);
        String director = token(staff("role_director"));
        String person = staff(null);

        Answer beyond = grant(operator, "USER", person, "role_super_admin", "TENANT", null, null);
        assertThat(beyond.status()).isEqualTo(403);
        assertThat(beyond.code()).isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
        assertThat(grant(operator, "USER", person, JobRoleCatalog.ACCOUNTANT, "TENANT", null, null).code()).isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
        assertThat(grant(operator, "USER", staff("role_director"), BusinessRoleCatalog.TEACHER, "SCHOOL", unit("erg", "school", null), null).code())
                .as("the target already holds more than the caller").isEqualTo("GRANT_EXCEEDS_OWN_ACCESS");
        assertThat(grant(operator, "USER", operatorId, BusinessRoleCatalog.TEACHER, "SCHOOL", unit("erg", "school", null), null).code())
                .isEqualTo("SELF_GRANT_NOT_ALLOWED");
        assertThat(grant(director, "USER", person, BusinessRoleCatalog.TEACHER, "SCHOOL", unit("erg", "school", null), null).status()).isEqualTo(403);
    }

    @Test
    void anExclusiveRoleStandsAlone() throws Exception {
        String admin = token(staff("role_super_admin"));

        assertThat(grant(admin, "USER", staff("role_director"), JobRoleCatalog.SEO, "TENANT", null, null).code()).isEqualTo("EXCLUSIVE_ROLE_CONFLICT");
        assertThat(grant(admin, "USER", staff(BusinessRoleCatalog.TEACHER), "role_director", "TENANT", null, null).code())
                .isEqualTo("EXCLUSIVE_ROLE_CONFLICT");
    }

    @Test
    void aGrantEndsByItselfAndCanBeExtended() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);
        Answer granted = grant(admin, "USER", person, JobRoleCatalog.SEO, "TENANT", null, expiry(5));
        String id = granted.read("$.data.id");
        assertThat(permissionsOf(token(person))).contains("cms.posts.create");
        assertThat(get("/grants?expiringWithinDays=30&principalId=" + person, admin).<List<String>>read("$.data.items[*].id")).containsExactly(id);

        commit(() -> jdbc.update("update user_role_assignments set created_at = now() - interval '2 days',"
                + " expires_at = now() - interval '1 minute' where id = ?", id));
        assertThat(permissionsOf(token(person))).as("a new session of the same person").isEmpty();
        assertThat(get("/grants?status=EXPIRED&principalId=" + person, admin).<List<String>>read("$.data.items[*].status")).containsExactly("EXPIRED");

        Answer extended = call(PATCH, "/grants/" + id, admin, "{" + expiry(60) + "}");
        assertThat(extended.<String>read("$.data.status")).isEqualTo("ACTIVE");
        assertThat(permissionsOf(token(person))).contains("cms.posts.create");
        assertThat(audited("ACCESS_GRANT_EXPIRY_CHANGED", id)).isEqualTo(1);
    }

    @Test
    void aGroupGrantReachesMembersAndLeavesWithThem() throws Exception {
        String admin = token(staff("role_super_admin"));
        String member = staff(null);
        String outsider = user("erg", "external", null);
        String token = token(member);
        String groupId = group(admin, "Nhóm web");
        assertThat(call(POST, "/groups", admin, "{\"name\":\"nhóm WEB\"}").code()).isEqualTo("GROUP_NAME_TAKEN");

        Answer joined = call(POST, "/groups/" + groupId + "/members", admin, "{\"userIds\":[\"" + member + "\"]}");
        assertThat(joined.<List<String>>read("$.data.members[*].userId")).containsExactly(member);
        assertThat(joined.<List<Boolean>>read("$.data.members[*].external")).containsExactly(false);
        assertThat(permissionsOf(token)).isEmpty();
        Answer grant = grant(admin, "GROUP", groupId, JobRoleCatalog.SEO, "TENANT", null, null);
        assertThat(grant.status()).as(grant.body()).isEqualTo(201);
        assertThat(permissionsOf(token)).contains("cms.posts.create");
        assertThat(get("/members/" + member, admin).<List<String>>read("$.data.grants[*].viaGroupName")).containsExactly("Nhóm web");
        assertThat(get("/groups", admin).<List<Integer>>read("$.data[?(@.id == '" + groupId + "')].memberCount")).containsExactly(1);

        assertThat(call(POST, "/groups/" + groupId + "/members", admin, "{\"userIds\":[\"" + outsider + "\"]}").code())
                .as("the group's grant has no end date").isEqualTo("EXPIRY_REQUIRED_FOR_EXTERNAL");
        assertThat(call(POST, "/groups/" + groupId + "/members", admin, "{\"userIds\":[\"" + staff("role_director") + "\"]}").code())
                .isEqualTo("EXCLUSIVE_ROLE_CONFLICT");

        assertThat(call(DELETE, "/groups/" + groupId + "/members/" + member, admin, null).status()).isEqualTo(204);
        assertThat(permissionsOf(token)).isEmpty();
        call(POST, "/groups/" + groupId + "/members", admin, "{\"userIds\":[\"" + member + "\"]}");
        assertThat(permissionsOf(token)).contains("cms.posts.create");
        assertThat(call(DELETE, "/groups/" + groupId, admin, null).status()).isEqualTo(204);
        assertThat(permissionsOf(token)).isEmpty();
        assertThat(get("/groups/" + groupId, admin).status()).isEqualTo(404);
        for (String action : List.of("ACCESS_GROUP_CREATED", "ACCESS_GROUP_MEMBERS_ADDED", "ACCESS_GROUP_MEMBER_REMOVED", "ACCESS_GROUP_DELETED")) {
            assertThat(audited(action, groupId)).as(action).isPositive();
        }
    }

    @Test
    void theLastAdministratorOfATenantStays() throws Exception {
        String tenant = "tenant-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String first = user(tenant, "erg", "role_super_admin");
        String second = user(tenant, "erg", null);
        String admin = token(first);
        Answer granted = grant(admin, "USER", second, "role_super_admin", "TENANT", null, null);
        assertThat(granted.status()).as(granted.body()).isEqualTo(201);
        String other = token(second);
        String firstGrant = get("/grants?principalId=" + first, admin).<List<String>>read("$.data.items[*].id").getFirst();

        assertThat(call(DELETE, "/grants/" + firstGrant, other, null).status()).isEqualTo(204);
        String lastGrant = granted.read("$.data.id");
        assertThat(call(DELETE, "/grants/" + lastGrant, other, null).code()).isEqualTo("LAST_ADMIN");
        assertThat(call(PATCH, "/grants/" + lastGrant, other, "{" + expiry(3) + "}").code()).isEqualTo("LAST_ADMIN");
    }

    @Test
    void aDatedGrantStopsAtItsDateForSomeoneAlreadySignedIn() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);
        String until = java.time.OffsetDateTime.now().plusSeconds(3).toString();
        Answer granted = grant(admin, "USER", person, JobRoleCatalog.SEO, "TENANT", null, "\"expiresAt\":\"" + until + "\"");
        assertThat(granted.status()).as(granted.body()).isEqualTo(201);
        String token = token(person);
        assertThat(permissionsOf(token)).contains("cms.posts.create");

        Thread.sleep(3_500);
        assertThat(permissionsOf(token)).as("the same sign-in, past the date").doesNotContain("cms.posts.create");
    }

    @Test
    void anAdministratorThroughAGroupCountsAsOneWhoStays() throws Exception {
        String tenant = "tenant-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String first = user(tenant, "erg", "role_super_admin");
        String second = user(tenant, "erg", null);
        String admin = token(first);
        String groupId = call(POST, "/groups", admin, "{\"name\":\"Quản trị viên\"}").read("$.data.id");
        call(POST, "/groups/" + groupId + "/members", admin, "{\"userIds\":[\"" + second + "\"]}");
        assertThat(grant(admin, "GROUP", groupId, "role_super_admin", "TENANT", null, null).status()).isEqualTo(201);
        String other = token(second);
        String firstGrant = get("/grants?principalId=" + first, admin).<List<String>>read("$.data.items[*].id").getFirst();

        assertThat(call(DELETE, "/grants/" + firstGrant, other, null).status()).as("the group still holds an administrator").isEqualTo(204);
        assertThat(call(DELETE, "/groups/" + groupId, other, null).status()).as("nobody takes the last one away, not even from themselves").isNotEqualTo(204);
    }

    @Test
    void aRoleHeldThroughTheOlderTableIsShownAndCanBeTakenBack() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);
        commit(() -> jdbc.update("insert into user_roles (user_id, role_id) values (?, ?)", person, BusinessRoleCatalog.ADMISSIONS));

        Answer grants = get("/grants?principalId=" + person, admin);
        String id = grants.<List<String>>read("$.data.items[*].id").getFirst();
        assertThat(grants.<List<String>>read("$.data.items[*].roleLabel")).containsExactly("Tuyển sinh");
        assertThat(call(PATCH, "/grants/" + id, admin, "{" + expiry(3) + "}").code()).isEqualTo("GRANT_NOT_EDITABLE");
        assertThat(call(DELETE, "/grants/" + id, admin, null).status()).isEqualTo(204);
        assertThat(get("/grants?principalId=" + person, admin).<Integer>read("$.data.total")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from user_roles where user_id = ?", Integer.class, person)).isZero();
    }

    @Test
    void explainNamesTheGrantOrWhatIsMissing() throws Exception {
        String admin = token(staff("role_super_admin"));
        String school = unit("erg", "school", null);
        String other = unit("erg", "school", null);
        String person = user("erg", "external", null);
        String grantId = grant(admin, "USER", person, PARTNER, "SCHOOL", school, expiry(10)).read("$.data.id");

        Answer yes = get("/explain?userId=" + person + "&action=lms.grade:view&scopeType=SCHOOL&scopeId=" + school, admin);
        assertThat(yes.<Boolean>read("$.data.allowed")).isTrue();
        assertThat(yes.<List<String>>read("$.data.reasons[*].grantId")).containsExactly(grantId);
        Answer elsewhere = get("/explain?userId=" + person + "&action=lms.grade:view&scopeType=SCHOOL&scopeId=" + other, admin);
        assertThat(elsewhere.<Boolean>read("$.data.allowed")).isFalse();
        Answer no = get("/explain?userId=" + person + "&permission=lms.grade.write", admin);
        assertThat(no.<List<String>>read("$.data.missing")).containsExactly("lms.grade.write");
        assertThat(get("/explain?userId=" + person + "&action=nothing", admin).code()).isEqualTo("UNKNOWN_ACTION");
    }

    @Test
    void theOverviewCountsAndAnotherTenantSeesNothingOfThis() throws Exception {
        String admin = token(staff("role_super_admin"));
        String tenant = "tenant-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String otherAdmin = token(user(tenant, "erg", "role_super_admin"));
        String groupId = group(admin, "Nhóm riêng " + tenant);
        String person = staff(null);
        String grantId = grant(admin, "USER", person, JobRoleCatalog.SEO, "TENANT", null, expiry(10)).read("$.data.id");

        Answer overview = get("/overview", admin);
        assertThat(overview.status()).as(overview.body()).isEqualTo(200);
        assertThat(overview.<Integer>read("$.data.grants.expiringIn30Days")).isPositive();
        assertThat(overview.<List<Map<String, Object>>>read("$.data.activity")).hasSize(14);
        assertThat(overview.<Integer>read("$.data.activity[13].actions")).isPositive();
        assertThat(overview.<List<String>>read("$.data.review[*].code")).contains("GRANTS_EXPIRING", "ADMIN_HOLDERS");
        assertThat(overview.<List<Object>>read("$.data.matrix.roles[0].cells")).hasSize(overview.<List<Object>>read("$.data.matrix.products").size());

        Answer other = get("/overview", otherAdmin);
        assertThat(other.<Integer>read("$.data.members")).isEqualTo(1);
        // Asked of the new tenant, where only the admin role is held: in "erg" other tests may hold every role by now.
        assertThat(other.<List<String>>read("$.data.review[*].code")).contains("ROLES_UNUSED").doesNotContain("GRANTS_EXPIRING");
        assertThat(other.<Integer>read("$.data.grants.total")).isEqualTo(1);
        assertThat(other.<Integer>read("$.data.groups")).isZero();
        assertThat(get("/groups/" + groupId, otherAdmin).status()).isEqualTo(404);
        assertThat(get("/members/" + person, otherAdmin).status()).isEqualTo(404);
        assertThat(get("/grants?principalId=" + person, otherAdmin).<Integer>read("$.data.total")).isZero();
        assertThat(call(DELETE, "/grants/" + grantId, otherAdmin, null).status()).isEqualTo(404);
        assertThat(grant(otherAdmin, "USER", person, JobRoleCatalog.SEO, "TENANT", null, null).status()).isEqualTo(404);
    }

    /** The daily figures come from the audit log; reading roles is not enough to see them. */
    @Test
    void theOverviewKeepsTheAuditFiguresFromWhoeverMayNotReadTheAuditLog() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);
        assertThat(grant(admin, "USER", person, JobRoleCatalog.CENTER_MANAGER, "CENTER", unit("erg", "center", null), null).status())
                .isEqualTo(201);
        String manager = token(person);

        Answer overview = get("/overview", manager);
        assertThat(overview.status()).isEqualTo(200);
        assertThat(overview.<List<Object>>read("$.data.activity")).isEmpty();
        assertThat(overview.<Object>read("$.data.denied14Days")).isNull();
        assertThat(get("/me/access", manager).<List<String>>read("$.data.widgets")).contains("admin.access.holders")
                .doesNotContain("admin.access.activity");
        assertThat(get("/overview", admin).<Object>read("$.data.denied14Days")).isNotNull();
    }

    @Test
    void theDormantListIsThePeopleTheOverviewCounts() throws Exception {
        String tenant = "tenant-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String admin = token(user(tenant, "erg", "role_super_admin"));
        String away = user(tenant, "erg", BusinessRoleCatalog.TEACHER);
        String neverSignedIn = user(tenant, "erg", BusinessRoleCatalog.TEACHER);
        String viaGroup = user(tenant, "erg", null);
        String newcomer = user(tenant, "erg", BusinessRoleCatalog.TEACHER);
        String noGrant = user(tenant, "erg", null);
        String locked = user(tenant, "erg", BusinessRoleCatalog.TEACHER);
        String student = user(tenant, "lms", BusinessRoleCatalog.STUDENT);
        String groupId = group(admin, "Nhóm ngủ quên");
        call(POST, "/groups/" + groupId + "/members", admin, "{\"userIds\":[\"" + viaGroup + "\"]}");
        assertThat(grant(admin, "GROUP", groupId, JobRoleCatalog.SEO, "TENANT", null, null).status()).isEqualTo(201);
        commit(() -> {
            for (String id : List.of(away, neverSignedIn, viaGroup, noGrant, locked, student)) {
                jdbc.update("update users set created_at = now() - interval '200 days' where id = ?", id);
            }
            jdbc.update("update users set last_login_at = now() - interval '100 days' where id = ?", away);
            jdbc.update("update users set status = 'LOCKED' where id = ?", locked);
        });

        Answer dormant = get("/members?dormantDays=90", admin);
        assertThat(dormant.<List<String>>read("$.data.items[*].userId")).containsExactlyInAnyOrder(away, neverSignedIn, viaGroup)
                .doesNotContain(newcomer);
        assertThat(get("/overview", admin).<List<Integer>>read("$.data.review[?(@.code == 'DORMANT_WITH_ACCESS')].count"))
                .containsExactly(dormant.<Integer>read("$.data.total"));
        assertThat(get("/members?dormantDays=120", admin).<List<String>>read("$.data.items[*].userId"))
                .containsExactlyInAnyOrder(neverSignedIn, viaGroup);
    }

    @Test
    void readersSeeJobTitlesNotTheOlderShortNames() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = staff(null);
        Answer made = grant(admin, "USER", person, BusinessRoleCatalog.PDT, "TENANT", null, null);

        assertThat(made.<String>read("$.data.roleLabel")).isEqualTo("Quản lý đào tạo");
        assertThat(get("/explain?userId=" + person + "&action=lms.grade:view", admin).<List<String>>read("$.data.reasons[*].roleLabel"))
                .containsExactly("Quản lý đào tạo");
        Answer overview = get("/overview", admin);
        assertThat(overview.<List<String>>read("$.data.holders[*].label")).contains("Admin hệ thống", "IT phần cứng")
                .doesNotContain("Quản trị", "Phòng đào tạo");
        assertThat(overview.<List<String>>read("$.data.matrix.roles[*].label")).contains("Admin hệ thống", "Quản lý đào tạo");
        assertThat(get("/screens", admin).<List<String>>read("$.data[?(@.code == 'admin.schools')].roles[*]"))
                .contains("Admin hệ thống", "Quản lý đào tạo").doesNotContain("Quản trị");
        assertThat(jdbc.queryForList("select details::text from audit_events where resource_id = ?", String.class,
                made.<String>read("$.data.id"))).anyMatch(text -> text.contains("Quản lý đào tạo"));
    }

    @Test
    void theCallersOpenRoutesComeWithEveryPathTheCatalogDecides() throws Exception {
        String admin = token(staff("role_super_admin"));
        String person = user("erg", "external", null);
        grant(admin, "USER", person, PARTNER, "SCHOOL", unit("erg", "school", null), expiry(10));

        Answer mine = get("/me/access", token(person));
        assertThat(mine.<List<String>>read("$.data.routes.allowed[*].code")).isEqualTo(mine.<List<String>>read("$.data.screens"));
        assertThat(mine.<List<String>>read("$.data.routes.allowed[*].path")).contains("/admin", "/admin/schools/list")
                .doesNotContain("/admin/employees", "/admin/access");
        assertThat(mine.<List<String>>read("$.data.routes.allowed[*].portal")).containsOnly("ADMIN");
        assertThat(mine.<List<String>>read("$.data.routes.known")).isEqualTo(ScreenCatalog.knownPaths());
    }

    @Test
    void membersAreStaffAndStudentsOnlyWhenAskedFor() throws Exception {
        String admin = token(staff("role_super_admin"));
        String student = user("erg", "lms", BusinessRoleCatalog.STUDENT);
        String teacher = staff(BusinessRoleCatalog.TEACHER);

        assertThat(get("/members?query=" + student, admin).<Integer>read("$.data.total")).isZero();
        assertThat(get("/members?query=" + student + "&roleId=" + BusinessRoleCatalog.STUDENT, admin).<Integer>read("$.data.total")).isEqualTo(1);
        // A pupil whose account is not of the student kind stays out too; a system account shows only once it holds a role.
        assertThat(get("/members?query=" + user("erg", "erg", BusinessRoleCatalog.STUDENT), admin).<Integer>read("$.data.total")).isZero();
        assertThat(get("/members?query=" + user("erg", "lms", BusinessRoleCatalog.TEACHER), admin).<Integer>read("$.data.total")).isEqualTo(1);
        assertThat(get("/members?query=" + user("erg", "seed", null), admin).<Integer>read("$.data.total")).isZero();
        assertThat(get("/members?query=" + user("erg", "seed", JobRoleCatalog.SEO), admin).<Integer>read("$.data.total")).isEqualTo(1);
        assertThat(get("/members?roleId=" + BusinessRoleCatalog.TEACHER + "&query=" + teacher, admin)
                .<List<String>>read("$.data.items[0].grants[*].roleLabel")).containsExactly("Giáo viên");
        Answer detail = get("/members/" + teacher, admin);
        assertThat(detail.<List<String>>read("$.data.screens[*].code")).contains("teacher.scores").doesNotContain("admin.home");
        assertThat(detail.<List<Object>>read("$.data.products")).hasSize(7);
        assertThat(get("/screens", admin).<List<String>>read("$.data[?(@.code == 'teacher.scores')].roles[*]")).contains("Giáo viên");
    }

    @Test
    void anOutsideAccountIsCreatedWithoutARoleAndStaffStillNeedOne() throws Exception {
        String admin = token(staff("role_super_admin"));
        String mail = "partner-" + java.util.UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        String body = "{\"primaryEmail\":\"" + mail + "\",\"fullName\":\"Hiệu trưởng A\",\"roleGroupIds\":[],\"policies\":[],"
                + "\"credentialDelivery\":\"EMAIL_INVITE\"";

        assertThat(createUser(admin, body + "}")).isBetween(400, 422);
        assertThat(createUser(admin, body + ",\"accountType\":\"partner\"}")).isBetween(400, 422);
        assertThat(createUser(admin, body + ",\"accountType\":\"external\"}")).isBetween(200, 201);
        assertThat(jdbc.queryForObject("select account_type from users where email = ?", String.class, mail)).isEqualTo("external");
        assertThat(get("/members?external=true&query=" + mail, admin).<Integer>read("$.data.total")).isEqualTo(1);
    }

    @Test
    void aCentreManagerRunsTheTeacherAccountsOfTheirCentreAlone() throws Exception {
        String admin = token(staff("role_super_admin"));
        String center = unit("erg", "center", null);
        String school = unit("erg", "school", center);
        String elsewhere = unit("erg", "school", null);
        String person = staff(null);
        assertThat(grant(admin, "USER", person, JobRoleCatalog.CENTER_MANAGER, "CENTER", center, null).status()).isEqualTo(201);
        String manager = token(person);
        String mine = teacherAt(school);
        String theirs = teacherAt(elsewhere);
        String active = "{\"status\":\"ACTIVE\"}";

        assertThat(put("/api/v1/admin/users/" + mine + "/status", manager, active)).isEqualTo(200);
        assertThat(put("/api/v1/admin/users/" + theirs + "/status", manager, active)).isEqualTo(403);
        assertThat(put("/api/v1/admin/users/" + staff(BusinessRoleCatalog.TEACHER) + "/status", manager, active))
                .as("a teacher tied to no unit is not the centre's").isEqualTo(403);
        assertThat(put("/api/v1/admin/users/" + staff("role_pdt_operator") + "/status", manager, active)).isEqualTo(403);

        String mail = "gv-" + java.util.UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        String body = "{\"primaryEmail\":\"" + mail + "\",\"fullName\":\"Giáo viên mới\",\"policies\":[],"
                + "\"credentialDelivery\":\"EMAIL_INVITE\",\"roleGroupIds\":[\"";
        assertThat(createUser(manager, body + "lms.instructor\"]}")).isBetween(200, 201);
        assertThat(jdbc.queryForList("select s.education_unit_id from user_access_scopes s join users u on u.id = s.user_id"
                + " where u.email = ?", String.class, mail)).containsExactly(school);
        assertThat(createUser(manager, body.replace(mail, "x" + mail) + "pdt_operator\"]}")).isEqualTo(403);
    }

    @Test
    void onlyTheSystemAdministratorEntersAnotherAccountAndEveryStepIsLogged() throws Exception {
        String adminId = staff("role_super_admin");
        String admin = token(adminId);
        String teacher = staff(BusinessRoleCatalog.TEACHER);
        String enter = "/api/v1/iam/impersonation/";
        String why = "{\"reason\":\"Kiểm tra lỗi sổ điểm\"}";

        assertThat(post(enter + teacher, token(staff("role_pdt_operator")), why).getStatus()).isEqualTo(403);
        assertThat(post(enter + teacher, admin, "{}").getStatus()).as("a reason is required").isEqualTo(400);
        assertThat(post(enter + adminId, admin, why).getStatus()).as("not oneself").isEqualTo(400);
        assertThat(post(enter + user("other-tenant", "erg", null), admin, why).getStatus()).as("another tenant").isEqualTo(404);

        var entered = post(enter + teacher, admin, why);
        assertThat(entered.getStatus()).isEqualTo(200);
        String inside = com.jayway.jsonpath.JsonPath.read(entered.getContentAsString(), "$.data.accessToken");
        ErgPrincipal principal = principals.fromBearerToken(inside).orElseThrow();
        assertThat(principal.userId()).isEqualTo(teacher);
        assertThat(com.erg.ergspringboot.platform.security.EnteredSession.by(principal)).isEqualTo(adminId);
        assertThat(permissionsOf(inside)).contains("lms.grade.write").doesNotContain("*");
        assertThat(queued("ACCESS_ACCOUNT_ENTERED", adminId)).contains("Kiểm tra lỗi sổ điểm").contains(teacher);

        assertThat(put("/api/v1/users/me/password", inside, "{\"currentPassword\":\"x\",\"newPassword\":\"Xx@123456789012\"}"))
                .as("the account stays its owner's").isEqualTo(403);
        assertThat(post("/api/v1/auth/logout-others", inside, "{}").getStatus()).isEqualTo(403);
        assertThat(post(enter + staff(null), inside, why).getStatus()).as("no further account from inside one").isEqualTo(403);

        assertThat(post(enter + "stop", admin, "{}").getStatus()).as("an ordinary session has nothing to leave").isEqualTo(400);
        assertThat(post(enter + "stop", inside, "{}").getStatus()).isEqualTo(200);
        assertThat(principals.fromBearerToken(inside)).isEmpty();
        assertThat(principals.fromBearerToken(admin)).isPresent();
        assertThat(queued("ACCESS_ACCOUNT_LEFT", teacher)).contains("\"enteredBy\"").contains(adminId);
    }

    /** The audit row as queued (the relay moves it to {@code audit_events} a moment later). */
    private String queued(String action, String actorId) {
        return jdbc.queryForObject("select coalesce((select payload::text from audit_outbox where payload::text like ?"
                + " and payload::text like ? limit 1), (select details::text || resource_id from audit_events"
                + " where action = ? and actor_id = ? limit 1))", String.class, "%" + action + "%", "%" + actorId + "%", action, actorId);
    }

    private org.springframework.mock.web.MockHttpServletResponse post(String path, String token, String body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .header("Authorization", "Bearer " + token).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(body)).andReturn().getResponse();
    }

    private String teacherAt(String unit) {
        String id = staff(BusinessRoleCatalog.TEACHER);
        commit(() -> jdbc.update("insert into user_access_scopes (id, user_id, education_unit_id, role, modules, created_at, updated_at)"
                + " values (?, ?, ?, 'lms.instructor', '', now(), now())", "scope_" + id, id, unit));
        return id;
    }

    private int put(String path, String token, String body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(path)
                .header("Authorization", "Bearer " + token).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(body)).andReturn().getResponse().getStatus();
    }

    private int createUser(String token, String body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/users")
                .header("Authorization", "Bearer " + token).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(body)).andReturn().getResponse().getStatus();
    }

    private List<String> units(String userId) throws Exception {
        return AccessScopeAssembler.values(principals.fromBearerToken(token(userId)).orElseThrow(),
                AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS);
    }

    private String group(String token, String name) throws Exception {
        Answer created = call(POST, "/groups", token, "{\"name\":\"" + name + "\",\"description\":\"thử\"}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return created.read("$.data.id");
    }

    private static String expiry(int days) {
        return "\"expiresAt\":\"" + OffsetDateTime.now().plusDays(days).toInstant() + "\"";
    }
}
