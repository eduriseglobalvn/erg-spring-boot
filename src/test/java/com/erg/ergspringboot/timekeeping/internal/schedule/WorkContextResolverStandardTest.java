package com.erg.ergspringboot.timekeeping.internal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.calendar.TeacherPeriod;
import com.erg.ergspringboot.timekeeping.persistence.TkPeriodLockRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRemoteRuleRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Teachers with a tenant-wide role get their school from the timetable; a shift made mid-month sets the whole month's standard. */
class WorkContextResolverStandardTest {

    private final SchoolSetupCache setups = mock(SchoolSetupCache.class);
    private final TeacherPeriodReader periods = mock(TeacherPeriodReader.class);
    private final WorkContextResolver resolver = new WorkContextResolver(mock(UserAccessScopeRepository.class),
            mock(UserRoleAssignmentRepository.class), mock(TkShiftRepository.class), mock(TkSiteRepository.class),
            mock(TkRemoteRuleRepository.class), mock(TkPeriodLockRepository.class), mock(TkRequestRepository.class),
            mock(SaturdayModeResolver.class), setups, periods);

    @Test
    void aShiftCreatedMidMonthCountsForTheWholeMonthStandardButNotForPunches() {
        TkShift shift = new TkShift();
        shift.setWeekdays(new Integer[] {1, 2, 3, 4, 5});
        shift.setCreatedAt(OffsetDateTime.of(2026, 12, 15, 3, 0, 0, 0, ZoneOffset.UTC));
        LocalDate firstMonday = LocalDate.of(2026, 12, 7);

        assertThat(WorkContextResolver.standardShiftOn(List.of(shift), firstMonday)).contains(shift);
        assertThat(WorkContextResolver.shiftOn(List.of(shift), firstMonday)).isEmpty();
        assertThat(WorkContextResolver.standardShiftOn(List.of(shift), LocalDate.of(2026, 11, 30))).isEmpty();
    }

    @Test
    void aTeacherWithoutSchoolScopeBelongsToTheConfiguredSchoolTheyTeachMostAt() {
        SchoolSetup configured = mock(SchoolSetup.class);
        when(configured.configured()).thenReturn(true);
        SchoolSetup bare = mock(SchoolSetup.class);
        when(setups.get(anyString(), anyString())).thenReturn(bare);
        when(setups.get("t", "vandon")).thenReturn(configured);
        when(periods.readMany(eq("t"), any(), any(), any())).thenReturn(Optional.of(Map.of("u", List.of(
                period("vandon"), period("vandon"), period("other"), period("other"), period("other")))));

        assertThat(resolver.schoolOf("t", "u")).contains("vandon");
        assertThat(resolver.schoolOf("t", "nobody")).isEmpty();
    }

    private static TeacherPeriod period(String school) {
        return new TeacherPeriod(Instant.EPOCH, Instant.EPOCH, "6A1", "Toán", null, "e", "c", "s", school, null, 1, 1, "MAIN");
    }
}
