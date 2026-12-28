package com.erg.ergspringboot.controller.lcms.graphql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolStudent;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolStudentPage;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolStudentStats;
import com.erg.ergspringboot.controller.lcms.graphql.LcmsSchoolOperationsGraphQlController.SchoolStudentsInput;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.school.SchoolQueryOperations;
import com.erg.ergspringboot.school.internal.read.SchoolOperationsReadService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** The account-list export: every caller sees usernames, only student managers get the shared default password. */
class LcmsSchoolStudentsDefaultPasswordTest {
    private final SchoolOperationsReadService reads = mock(SchoolOperationsReadService.class);
    private LcmsSchoolOperationsGraphQlController controller;

    @BeforeEach
    void setUp() {
        ErgAuthProperties authProperties = new ErgAuthProperties();
        authProperties.setStudentDefaultPassword("default-for-test");
        controller = new LcmsSchoolOperationsGraphQlController(
                new SchoolQueryOperations(reads, authProperties), new GraphQlAccessSupport(new ErgPolicyService()));
        SchoolStudent student = new SchoolStudent("s1", "HS001", "An", null, "6", "6A", null, List.of(), "ACTIVE", null, "an.hs001",
                "class-1", "0");
        when(reads.students("tenant-a", "school-a", null, null, null, null, 0, 200)).thenReturn(new SchoolStudentPage(
                List.of(student), 0, 200, 1, 1, false, false, new SchoolStudentStats(1, 0, 1, 1, 1), null));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void studentManagerGetsUsernamesAndTheDefaultPassword() {
        authenticate("lms.school.read", "lms.student.manage");

        SchoolStudentPage page = controller.schoolStudents(input());

        assertThat(page.items()).extracting(SchoolStudent::username).containsExactly("an.hs001");
        assertThat(page.studentDefaultPassword()).isEqualTo("default-for-test");
        assertThat(page.toString()).doesNotContain("default-for-test");
    }

    @Test
    void readOnlyCallerNeverGetsTheDefaultPassword() {
        authenticate("lms.school.read");

        assertThat(controller.schoolStudents(input()).studentDefaultPassword()).isNull();
    }

    private SchoolStudentsInput input() {
        return new SchoolStudentsInput(null, "school-a", null, null, null, null, 0, 200);
    }

    private void authenticate(String... permissions) {
        ErgPrincipal principal = new ErgPrincipal("user-1", "session-1", "tenant-a", List.of("staff"),
                List.of(permissions), List.of(), List.of("lcms"), "staff", "tenant",
                Map.of("managedClassIds", List.of(), "managedEducationUnitIds", List.of("school-a")));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }
}
