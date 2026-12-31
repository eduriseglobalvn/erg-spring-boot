package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog.JobRole;
import com.erg.ergspringboot.authorization.catalog.PermissionCatalog.PermissionDef;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class JobRoleCatalogTest {

    @Test
    void everyRunningRoleHasAJobTitleExactlyOnce() {
        List<String> ids = JobRoleCatalog.all().stream().map(job -> job.role().id()).toList();
        assertThat(ids).doesNotHaveDuplicates()
                .containsAll(BusinessRoleCatalog.all().stream().map(BusinessRole::id).toList())
                .hasSize(BusinessRoleCatalog.all().size() + JobRoleCatalog.consoleRoles().size());
        assertThat(ids).allSatisfy(id -> assertThat(id.length()).as("roles.id is varchar(36)").isLessThanOrEqualTo(36));
    }

    @Test
    void consoleRolesStayOutOfTheOldCatalogAndScreens() {
        // The older account screens read BusinessRoleCatalog; a console role is given only through the access console.
        Set<String> running = new HashSet<>();
        BusinessRoleCatalog.all().forEach(role -> running.add(role.id()));
        assertThat(JobRoleCatalog.consoleRoles()).extracting(BusinessRole::id)
                .containsExactly(JobRoleCatalog.ACCOUNTANT, JobRoleCatalog.CENTER_MANAGER,
                        JobRoleCatalog.PARTNER_PRINCIPAL, JobRoleCatalog.SEO,
                        JobRoleCatalog.SEO_MANAGER, JobRoleCatalog.IT_SOFTWARE)
                .doesNotContainAnyElementsOf(running);
        Set<String> runningCodes = new HashSet<>();
        BusinessRoleCatalog.all().forEach(role -> runningCodes.add(role.code()));
        assertThat(JobRoleCatalog.consoleRoles()).extracting(BusinessRole::code).doesNotContainAnyElementsOf(runningCodes);
    }

    @Test
    void consoleRolesHoldOnlyKnownPermissionsAndNoneOfTheDangerousOnes() {
        Set<String> known = new HashSet<>();
        for (PermissionDef def : PermissionCatalog.all()) {
            known.add(def.name());
        }
        for (BusinessRole role : JobRoleCatalog.consoleRoles()) {
            assertThat(known).as(role.id()).containsAll(role.permissions());
            assertThat(role.permissions()).as(role.id())
                    .doesNotContain("*", "audit.manage", "audit.export", "api-keys.manage", "operations.manage",
                            "lms.admin", "lms.manage", "content.manage", "ams.admin", "ams.delete")
                    .contains("account.self.read", "account.self.password.change");
        }
    }

    @Test
    void eachConsoleRoleKeepsItsBoundaries() {
        Set<String> accountant = role(JobRoleCatalog.ACCOUNTANT).permissions();
        assertThat(accountant).contains("timekeeping.read", "ams.cost.read", "ams.depreciation.close", "ams.depreciation.export",
                        "lms.report.export")
                .doesNotContain("ams.finance", "ams.cost.edit", "ams.asset.manage", "timekeeping.manage", "timekeeping.approve", "lms.grade.read", "lms.student.read",
                        "users.manage", "users.read");

        Set<String> center = role(JobRoleCatalog.CENTER_MANAGER).permissions();
        assertThat(center).contains("lms.class.manage", "lms.student.manage", "lms.grade.finalize", "timekeeping.approve",
                        "users.manage", "rbac.role.assign", "ams.incident.report", "ams.asset.read")
                .doesNotContain("ams.read", "ams.lot.read", "ams.cost.read", "ams.chart.cost", "lms.school.create", "lms.school.archive", "lms.grade.write", "timekeeping.manage",
                        "lms.schedule.manage", "curriculum.manage", "users.activity.read", "audit.read");
        assertThat(job(JobRoleCatalog.CENTER_MANAGER).scopeTypes()).containsExactly("CENTER", "SCHOOL");

        Set<String> seo = role(JobRoleCatalog.SEO).permissions();
        assertThat(seo).contains("cms.posts.create", "content.lifecycle.submit")
                .doesNotContain("content.lifecycle.approve", "content.lifecycle.publish", "cms.posts.delete", "seo.manage",
                        "admin.workspace.access");
        assertThat(role(JobRoleCatalog.SEO_MANAGER).permissions()).containsAll(seo)
                .contains("content.lifecycle.publish", "cms.posts.delete", "seo.manage");

        Set<String> it = role(JobRoleCatalog.IT_SOFTWARE).permissions();
        assertThat(it).contains("support.ticket.manage", "audit.read", "enterprise.connectors.manage")
                .doesNotContain("users.manage", "rbac.role.assign", "lms.grade.write", "lms.student.manage");
        for (String name : it) {
            // IT reads; the only things it changes are support answers, connectors and its own account.
            if (PermissionCatalog.kindOf(name).orElseThrow() == PermissionKind.SUA) {
                assertThat(name).as("write permission of IT phần mềm").startsWith("enterprise.connectors.");
            }
        }
    }

    @Test
    void onlyConsoleAndCustomRolesAreConsoleOnly() {
        assertThat(JobRoleCatalog.consoleRoles()).allMatch(role -> JobRoleCatalog.isConsoleOnly(role.id()));
        assertThat(BusinessRoleCatalog.all()).noneMatch(role -> JobRoleCatalog.isConsoleOnly(role.id()));
        assertThat(JobRoleCatalog.isConsoleOnly("role_c_1234")).isTrue();
        assertThat(JobRoleCatalog.isConsoleOnly(null)).isFalse();
    }

    @Test
    void thePartnerPrincipalOnlyReadsOneSchool() {
        JobRole principal = job(JobRoleCatalog.PARTNER_PRINCIPAL);
        assertThat(principal.scopeTypes()).containsExactly("SCHOOL");
        assertThat(principal.role().permissions()).hasSize(27);
        for (String name : principal.role().permissions()) {
            assertThat(PermissionCatalog.kindOf(name).orElseThrow()).as(name).isNotEqualTo(PermissionKind.SUA);
            assertThat(name).doesNotStartWith("users.").doesNotStartWith("timekeeping.").doesNotStartWith("rbac.")
                    .doesNotStartWith("audit.").doesNotStartWith("cms.").doesNotStartWith("crm.").doesNotStartWith("ams.")
                    .doesNotStartWith("lms.quiz.").doesNotStartWith("lms.exercise.").doesNotStartWith("lms.resource.");
        }
    }

    @Test
    void snapshotMatches() throws IOException {
        StringBuilder actual = new StringBuilder();
        for (BusinessRole role : JobRoleCatalog.consoleRoles()) {
            actual.append("## ").append(role.id()).append('\n');
            for (String name : new TreeSet<>(role.permissions())) {
                actual.append(name).append('\n');
            }
            actual.append('\n');
        }
        try (InputStream in = getClass().getResourceAsStream("/rbac/console-role-permissions.snapshot.txt")) {
            assertThat(in).as("snapshot resource").isNotNull();
            String expected = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            // To accept an intended change, regenerate src/test/resources/rbac/console-role-permissions.snapshot.txt.
            assertThat(actual.toString()).isEqualTo(expected);
        }
    }

    private static JobRole job(String id) {
        return JobRoleCatalog.find(id).orElseThrow();
    }

    private static BusinessRole role(String id) {
        return job(id).role();
    }
}
