package com.erg.ergspringboot.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class GrantReachTest {

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void grantsThatReachTheSamePlaceNeedNoList() {
        assertThat(GrantReach.attribute(List.of(
                new GrantReach.Entry(List.of("a.read"), List.of("s1"), List.of(), null),
                new GrantReach.Entry(List.of("b.read"), List.of("s1"), List.of(), null)))).isEmpty();
        assertThat(GrantReach.attribute(List.of(
                new GrantReach.Entry(List.of(), List.of(), List.of(), null),
                new GrantReach.Entry(List.of("b.read"), List.of("s1"), List.of(), null)))).as("an empty older part").isEmpty();
    }

    @Test
    void aPermissionOpensOnlyTheSchoolsOfTheGrantsThatGiveIt() {
        ErgPrincipal principal = twoRoles();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(units(principal)).as("before any permission check: the union").containsExactly("s1", "s2");

        GrantReach.open(principal, List.of("lms.grade.write"));
        assertThat(units(principal)).containsExactly("s2");
        assertThat(AccessScopeAssembler.from(principal).managedIds(AccessScopeSet.CLASS)).containsExactly("c2");

        GrantReach.open(principal, List.of("lms.class.read"));
        assertThat(units(principal)).as("both roles read classes").containsExactly("s1", "s2");

        GrantReach.open(principal, List.of("lms.school.update"));
        assertThat(units(principal)).as("a wildcard of one grant").containsExactly("s1");

        GrantReach.open(principal, List.of("profile.self"));
        assertThat(units(principal)).as("a permission no grant names keeps the last answer").containsExactly("s1");
        assertThat(GrantReach.unitsOf(principal, "lms.grade.write")).containsExactly("s2");
    }

    @Test
    void anAccountWithOneReachIsLeftAlone() {
        ErgPrincipal plain = ErgPrincipal.authenticated("u", "s", "erg", List.of("teacher"), List.of("lms.class.read"),
                List.of(), List.of(), "erg", "user", Map.of("managedEducationUnitIds", List.of("s1")));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        GrantReach.open(plain, List.of("lms.class.read"));
        assertThat(units(plain)).containsExactly("s1");
        assertThat(GrantReach.unitsOf(plain, "anything")).containsExactly("s1");
    }

    @Test
    void theDirectorsReadingReachDoesNotBecomeAWritingReach() {
        ErgPrincipal principal = ErgPrincipal.authenticated("u", "s", "erg", List.of(), List.of("timekeeping.approve", "crm.read"),
                List.of(), List.of(), "erg", "user", Map.of(
                        "managedEducationUnitIds", List.of("*"),
                        GrantReach.ATTRIBUTE, List.of(
                                Map.of("p", List.of("timekeeping.approve"), "u", List.of("*"), "c", List.of("*"), "w", List.of("s1")),
                                Map.of("p", List.of("crm.read"), "u", List.of("s9"), "c", List.of()))));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        GrantReach.open(principal, List.of("timekeeping.approve"));
        assertThat(AccessScopeAssembler.writableUnitIds(principal)).contains(List.of("s1"));
        GrantReach.open(principal, List.of("crm.read"));
        assertThat(AccessScopeAssembler.writableUnitIds(principal)).isEmpty();
        assertThat(units(principal)).containsExactly("s9");
    }

    private static List<String> units(ErgPrincipal principal) {
        return AccessScopeAssembler.values(principal, AccessScopeAssembler.MANAGED_EDUCATION_UNIT_IDS);
    }

    private static ErgPrincipal twoRoles() {
        return ErgPrincipal.authenticated("u", "s", "erg", List.of("a", "b"),
                List.of("lms.class.read", "lms.grade.write", "lms.school.*"), List.of(), List.of(), "erg", "user", Map.of(
                        "managedEducationUnitIds", List.of("s1", "s2"),
                        "managedClassIds", List.of("c2"),
                        GrantReach.ATTRIBUTE, List.of(
                                Map.of("p", List.of("lms.class.read", "lms.school.*"), "u", List.of("s1"), "c", List.of()),
                                Map.of("p", List.of("lms.class.read", "lms.grade.write"), "u", List.of("s2"), "c", List.of("c2")))));
    }
}
