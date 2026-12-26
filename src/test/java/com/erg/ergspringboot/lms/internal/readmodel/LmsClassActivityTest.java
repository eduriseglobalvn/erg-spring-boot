package com.erg.ergspringboot.lms.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.LmsAcademicRecordOperations;
import com.erg.ergspringboot.lms.LmsClassScoreBoardOperations;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassActivityReader.ActivityRow;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassActivityReader.ActivityStudent;
import com.erg.ergspringboot.lms.internal.readmodel.LmsClassScoreBoardGraphQlController.ClassActivityInput;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class LmsClassActivityTest {

    private final GraphQlAccessSupport access = mock(GraphQlAccessSupport.class);
    private final LmsAcademicRecordOperations records = mock(LmsAcademicRecordOperations.class);
    private final LmsClassActivityReader reader = mock(LmsClassActivityReader.class);
    private final ErgPrincipal principal = mock(ErgPrincipal.class);
    private final LmsClassScoreBoardGraphQlController controller =
            new LmsClassScoreBoardGraphQlController(mock(LmsClassScoreBoardOperations.class), access, records, reader);

    @Test
    void readsTheClassWithTheScoreBoardChecksAndTheLast60DaysByDefault() {
        when(access.currentPrincipal()).thenReturn(principal);
        when(access.verifiedTenantId(principal, null)).thenReturn("t1");
        when(records.schoolOfClass("t1", "c1")).thenReturn("s1");

        controller.classActivity(new ClassActivityInput(null, "c1", null, null));

        verify(access).assertPermission(principal, "lms.grade.read", "lms.manage", "*");
        verify(access).assertClassScope(principal, "c1", "s1");
        org.mockito.ArgumentCaptor<Instant> from = org.mockito.ArgumentCaptor.forClass(Instant.class);
        org.mockito.ArgumentCaptor<Instant> to = org.mockito.ArgumentCaptor.forClass(Instant.class);
        verify(reader).activity(eq("t1"), eq("c1"), from.capture(), to.capture());
        assertThat(Duration.between(from.getValue(), to.getValue())).isEqualTo(Duration.ofDays(60));
    }

    @Test
    void aTeacherWithoutScopeOverTheClassReadsNothing() {
        when(access.currentPrincipal()).thenReturn(principal);
        when(access.verifiedTenantId(principal, null)).thenReturn("t1");
        when(records.schoolOfClass("t1", "c1")).thenReturn("s1");
        doThrow(new AccessDeniedException("no")).when(access).assertClassScope(principal, "c1", "s1");

        assertThatThrownBy(() -> controller.classActivity(new ClassActivityInput(null, "c1", null, null)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reader);
    }

    @Test
    void withoutTheGradePermissionNothingIsRead() {
        when(access.currentPrincipal()).thenReturn(principal);
        doThrow(new AccessDeniedException("no")).when(access).assertPermission(principal, "lms.grade.read", "lms.manage", "*");

        assertThatThrownBy(() -> controller.classActivity(new ClassActivityInput(null, "c1", null, null)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reader, records);
    }

    @Test
    void aBadOrBackwardWindowIsRejected() {
        when(access.currentPrincipal()).thenReturn(principal);
        when(access.verifiedTenantId(principal, null)).thenReturn("t1");
        assertThatThrownBy(() -> controller.classActivity(new ClassActivityInput(null, "c1", "yesterday", null)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> controller.classActivity(
                new ClassActivityInput(null, "c1", "2026-12-02T00:00:00Z", "2026-12-01T00:00:00Z")))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(reader);
    }

    @Test
    void totalsCountTheWindowAndTakeTheNewestHandIn() {
        Map<String, ActivityStudent> students = new LinkedHashMap<>();
        students.put("a", new ActivityStudent("a", "A1", "An", 0, 0, 40, 25, null));
        students.put("b", new ActivityStudent("b", "B1", "Bình", 0, 0, 0, 0, null));
        List<ActivityRow> rows = List.of(row("a", "PRACTICE", "2026-12-03T00:00:00Z"), row("a", "ASSIGNMENT", "2026-12-02T00:00:00Z"),
                row("a", "ASSIGNMENT", "2026-12-01T00:00:00Z"));

        assertThat(LmsClassActivityReader.totals(students, rows)).containsExactly(
                new ActivityStudent("a", "A1", "An", 2, 1, 40, 25, "2026-12-03T00:00:00Z"),
                new ActivityStudent("b", "B1", "Bình", 0, 0, 0, 0, null));
    }

    @Test
    void theSeasonIsTheSchoolYearInVietnamTime() {
        assertThat(LmsClassActivityReader.schoolYearStart(Instant.parse("2026-12-13T00:00:00Z"))).isEqualTo("2026-08-31T17:00:00Z");
        assertThat(LmsClassActivityReader.schoolYearStart(Instant.parse("2027-08-31T16:59:00Z"))).isEqualTo("2026-08-31T17:00:00Z");
        assertThat(LmsClassActivityReader.schoolYearStart(Instant.parse("2027-08-31T17:00:00Z"))).isEqualTo("2027-08-31T17:00:00Z");
    }

    private static ActivityRow row(String student, String kind, String at) {
        return new ActivityRow("x" + at, student, kind, null, null, null, null, 1, null, null, null, null, at, null, null, null);
    }
}
