package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog.JobRole;
import com.erg.ergspringboot.authorization.catalog.JobRoleCatalog.Status;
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
        List<String> active = JobRoleCatalog.all().stream().filter(job -> job.status() == Status.ACTIVE)
                .map(job -> job.role().id()).toList();
        assertThat(active).containsExactlyInAnyOrderElementsOf(
                BusinessRoleCatalog.all().stream().map(BusinessRole::id).toList());
    }

    @Test
    void proposedRolesStayOutOfTheRunningCatalog() {
        // BusinessRoleSynchronizer writes BusinessRoleCatalog.all() to the database; a proposed role must not be in it.
        Set<String> running = new HashSet<>();
        BusinessRoleCatalog.all().forEach(role -> running.add(role.id()));
        assertThat(JobRoleCatalog.proposed()).extracting(BusinessRole::id)
                .containsExactly(JobRoleCatalog.ACCOUNTANT, JobRoleCatalog.CENTER_MANAGER, JobRoleCatalog.SEO,
                        JobRoleCatalog.SEO_MANAGER, JobRoleCatalog.IT_SOFTWARE)
                .doesNotContainAnyElementsOf(running);
        Set<String> runningCodes = new HashSet<>();
        BusinessRoleCatalog.all().forEach(role -> runningCodes.add(role.code()));
        assertThat(JobRoleCatalog.proposed()).extracting(BusinessRole::code).doesNotContainAnyElementsOf(runningCodes);
    }

    @Test
    void proposedRolesHoldOnlyKnownPermissionsAndNoneOfTheDangerousOnes() {
        Set<String> known = new HashSet<>();
        for (PermissionDef def : PermissionCatalog.all()) {
            known.add(def.name());
        }
        for (BusinessRole role : JobRoleCatalog.proposed()) {
            assertThat(known).as(role.id()).containsAll(role.permissions());
            assertThat(role.permissions()).as(role.id())
                    .doesNotContain("*", "audit.manage", "audit.export", "api-keys.manage", "operations.manage",
                            "lms.admin", "lms.manage", "content.manage", "ams.admin", "ams.delete")
                    .contains("account.self.read", "account.self.password.change");
        }
    }

    @Test
    void eachProposedRoleKeepsItsBoundaries() {
        Set<String> accountant = role(JobRoleCatalog.ACCOUNTANT).permissions();
        assertThat(accountant).contains("timekeeping.read", "ams.finance", "lms.report.export")
                .doesNotContain("timekeeping.manage", "timekeeping.approve", "lms.grade.read", "lms.student.read",
                        "users.manage", "users.read");

        Set<String> center = role(JobRoleCatalog.CENTER_MANAGER).permissions();
        assertThat(center).contains("lms.class.manage", "lms.student.manage", "lms.grade.finalize", "timekeeping.approve",
                        "users.manage", "rbac.role.assign")
                .doesNotContain("lms.school.create", "lms.school.archive", "lms.grade.write", "timekeeping.manage",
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
    void snapshotMatches() throws IOException {
        StringBuilder actual = new StringBuilder();
        for (BusinessRole role : JobRoleCatalog.proposed()) {
            actual.append("## ").append(role.id()).append('\n');
            for (String name : new TreeSet<>(role.permissions())) {
                actual.append(name).append('\n');
            }
            actual.append('\n');
        }
        try (InputStream in = getClass().getResourceAsStream("/rbac/proposed-role-permissions.snapshot.txt")) {
            assertThat(in).as("snapshot resource").isNotNull();
            String expected = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            // To accept an intended change, regenerate src/test/resources/rbac/proposed-role-permissions.snapshot.txt.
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
