package com.erg.ergspringboot.lms.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPolicyService;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class LmsClassRosterGraphQlControllerTest {

    private final LmsClassRosterReadUseCase rosters = mock(LmsClassRosterReadUseCase.class);
    private final LmsClassRosterGraphQlController controller =
            new LmsClassRosterGraphQlController(rosters, new GraphQlAccessSupport(new ErgPolicyService()));

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void readsManagedClassesOnceAndHidesScoresWithoutTheGradePermission() {
        authenticate(principal("tenant-a", List.of("lms.class.read"), List.of(), List.of("class-1"), List.of("school-2")));
        List<Classroom> classes = List.of(classroom("class-1", "school-1"), classroom("class-2", "school-2"));
        when(rosters.classes("tenant-a", List.of("class-1", "class-2"))).thenReturn(classes);

        controller.classRosters(List.of("class-1", " class-2 ", "class-1"), true);

        verify(rosters).rosters("tenant-a", classes, true, false);
    }

    @Test
    void refusesTheWholeRequestWhenOneClassIsOutOfScope() {
        authenticate(principal("tenant-a", List.of("lms.class.read"), List.of(), List.of("class-1"), List.of()));
        when(rosters.classes(any(), any())).thenReturn(List.of(classroom("class-1", "school-1"), classroom("class-9", "school-9")));

        assertThatThrownBy(() -> controller.classRosters(List.of("class-1", "class-9"), null)).isInstanceOf(ForbiddenException.class);
        verify(rosters, never()).rosters(any(), any(), anyBoolean(), anyBoolean());
    }

    @Test
    void refusesMoreClassesThanTheLimit() {
        authenticate(principal("tenant-a", List.of("lms.class.read"), List.of(), List.of("*"), List.of()));
        List<String> ids = IntStream.rangeClosed(0, LmsClassRosterGraphQlController.MAX_CLASSES).mapToObj(index -> "class-" + index).toList();

        assertThatThrownBy(() -> controller.classRosters(ids, null)).isInstanceOf(BadRequestException.class);
    }

    private static Classroom classroom(String id, String schoolId) {
        Classroom classroom = new Classroom();
        classroom.setId(id);
        classroom.setSchoolId(schoolId);
        return classroom;
    }

    private void authenticate(ErgPrincipal principal) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of())
        );
    }

    private ErgPrincipal principal(
            String tenantId,
            List<String> permissions,
            List<String> deniedPermissions,
            List<String> managedClassIds,
            List<String> managedEducationUnitIds
    ) {
        return new ErgPrincipal(
                "teacher-1",
                "session-1",
                tenantId,
                List.of("teacher"),
                permissions,
                deniedPermissions,
                List.of("lms"),
                "teacher",
                "school",
                Map.of(
                        "managedClassIds", managedClassIds,
                        "managedEducationUnitIds", managedEducationUnitIds
                )
        );
    }
}
