package com.erg.ergspringboot.authorization.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AccessRoleTest {

    @Test
    void savingEveryRoleUnchangedChangesNothing() {
        for (JobRoleCatalog.JobRole job : JobRoleCatalog.all()) {
            AccessRole role = AccessRole.builtIn(job);
            assertThat(AccessRole.withSwitches(role.permissions(), role.actions())).as(role.id()).isEqualTo(role.permissions());
            assertThat(role.adjusted()).isZero();
        }
    }

    @Test
    void movingAnySingleSwitchMovesOnlyThatSwitchForEveryRole() {
        for (JobRoleCatalog.JobRole job : JobRoleCatalog.all()) {
            AccessRole role = AccessRole.builtIn(job);
            if (role.kind() == AccessRole.Kind.LOCKED) continue;
            for (String ref : ResourceCatalog.actionsByRef().keySet()) {
                Set<String> wanted = new LinkedHashSet<>(role.actions());
                if (!wanted.remove(ref)) wanted.add(ref);
                Set<String> after = AccessRole.withSwitches(role.permissions(), wanted);
                assertThat(AccessRole.switchesOn(after)).as("%s moves %s", role.id(), ref).isEqualTo(sorted(wanted));
                assertThat(new AccessRole(role.id(), "", "", "", "", null, null, role.kind(), null, false, null,
                        role.defaults(), after, 1, null).adjusted()).isEqualTo(1);
            }
        }
    }

    @Test
    void onlyTheReadOnlyRolesMayGoToAnOutsiderWithoutConfirmation() {
        assertThat(JobRoleCatalog.all().stream().map(AccessRole::builtIn).filter(AccessRole::viewOnly).map(AccessRole::id))
                .containsExactly(JobRoleCatalog.PARTNER_PRINCIPAL);
        assertThat(AccessRole.writes("support.ticket.manage")).isTrue();
        assertThat(AccessRole.writes("*")).isTrue();
        assertThat(AccessRole.writes("lms.grade.export")).isFalse();
    }

    private static Set<String> sorted(Set<String> refs) {
        Set<String> inOrder = new LinkedHashSet<>(ResourceCatalog.actionsByRef().keySet());
        inOrder.retainAll(refs);
        return inOrder;
    }
}
