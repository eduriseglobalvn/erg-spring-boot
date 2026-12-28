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
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.users.persistence.organization.UserAccessScopeRepository;
import java.math.BigDecimal;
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
    private final EducationUnitRepository units = mock(EducationUnitRepository.class);
    private final WorkContextResolver resolver = new WorkContextResolver(mock(UserAccessScopeRepository.class),
            mock(UserRoleAssignmentRepository.class), mock(TkShiftRepository.class), mock(TkSiteRepository.class),
            mock(TkRemoteRuleRepository.class), mock(TkPeriodLockRepository.class), mock(TkRequestRepository.class),
            mock(SaturdayModeResolver.class), setups, periods,
            units);

    @Test
    void aShiftCreatedMidMonthCountsForTheWholeMonthStandardButNotForPunches() {
        TkShift shift = new TkShift();
        shift.setSchoolId("school");
        shift.setWeekdays(new Integer[] {1, 2, 3, 4, 5});
        shift.setCreatedAt(OffsetDateTime.of(2026, 12, 15, 3, 0, 0, 0, ZoneOffset.UTC));
        LocalDate firstMonday = LocalDate.of(2026, 12, 7);

        assertThat(ShiftRules.standardShiftOn(List.of(shift), firstMonday)).contains(shift);
        assertThat(ShiftRules.shiftOn(List.of(shift), firstMonday)).isEmpty();
        assertThat(ShiftRules.standardShiftOn(List.of(shift), LocalDate.of(2026, 11, 30))).isEmpty();
    }

    @Test
    void theDaysAShiftWasSwitchedOffAreNotStandard() {
        for (String school : new String[] {null, "school"}) {
            TkShift before = saturdayShift(school, 11, 1);
            before.setDeactivatedAt(Instant.parse("2026-12-10T03:00:00Z"));
            TkShift again = saturdayShift(school, 12, 24);
            List<TkShift> shifts = List.of(before, again);

            assertThat(ShiftRules.standardShiftOn(shifts, LocalDate.of(2026, 12, 5))).contains(before);
            assertThat(ShiftRules.standardShiftOn(shifts, LocalDate.of(2026, 12, 12))).isEmpty();
            assertThat(ShiftRules.standardShiftOn(shifts, LocalDate.of(2026, 12, 19))).isEmpty();
            assertThat(ShiftRules.standardShiftOn(shifts, LocalDate.of(2026, 12, 26))).contains(again);
        }
    }

    @Test
    void aCompanySundayAddedMidMonthDoesNotReachBackIntoDaysTheCompanyDecided() {
        TkShift week = shift(null, 11, 1, 1, 2, 3, 4, 5);
        TkShift sunday = shift(null, 12, 15, 7);
        List<TkShift> shifts = List.of(week, sunday);

        assertThat(ShiftRules.standardShiftOn(shifts, LocalDate.of(2026, 12, 6))).isEmpty();
        assertThat(ShiftRules.standardShiftOn(shifts, LocalDate.of(2026, 12, 20))).contains(sunday);
    }

    @Test
    void monthsBeforeTheCompanyRuleFollowTheSchoolsShiftOfThatMonth() {
        TkShift company = shift(null, 12, 15, 1);
        TkShift school = shift("school", 11, 10, 1);

        assertThat(ShiftRules.standardShiftOn(List.of(company, school), LocalDate.of(2026, 11, 2)))
                .contains(school);
    }

    @Test
    void theMonthTheCompanyRuleStartsIsDecidedByTheCompanyWhole() {
        TkShift week = shift(null, 12, 25, 1, 2, 3, 4, 5);
        TkShift saturday = shift(null, 12, 25, 6);
        TkShift everyDay = shift("school", 10, 1, 1, 2, 3, 4, 5, 6, 7);
        week.setWorkUnits(BigDecimal.ONE);
        saturday.setWorkUnits(new BigDecimal("0.5"));
        everyDay.setWorkUnits(BigDecimal.ONE);

        for (List<TkShift> shifts : List.of(List.of(week, saturday), List.of(week, saturday, everyDay))) {
            assertThat(december(shifts)).isEqualByComparingTo("25");
        }
        assertThat(ShiftRules.standardUnits(List.of(week, saturday, everyDay), LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30))).isEqualByComparingTo("30");

        TkShift sunday = shift(null, 12, 28, 7);
        assertThat(ShiftRules.standardShiftOn(List.of(week, sunday, everyDay), LocalDate.of(2026, 12, 20)))
                .isEmpty();

        // switched off the day after the start: the Saturdays before it stay; on the first day: they do not
        saturday.setDeactivatedAt(Instant.parse("2026-12-26T03:00:00Z"));
        assertThat(december(List.of(week, saturday))).isEqualByComparingTo("24.5");
        saturday.setDeactivatedAt(Instant.parse("2026-12-25T03:00:00Z"));
        assertThat(december(List.of(week, saturday))).isEqualByComparingTo("23");
    }

    private static BigDecimal december(List<TkShift> shifts) {
        return ShiftRules.standardUnits(shifts, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
    }

    private static TkShift saturdayShift(String school, int month, int day) {
        return shift(school, month, day, 6);
    }

    private static TkShift shift(String school, int month, int day, Integer... weekdays) {
        TkShift shift = new TkShift();
        shift.setSchoolId(school);
        shift.setWeekdays(weekdays);
        shift.setCreatedAt(OffsetDateTime.of(2026, month, day, 3, 0, 0, 0, ZoneOffset.UTC));
        return shift;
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

    @Test
    void aFailedCalendarReadGivesNoFallbackSchool() {
        TkShift company = shift(null, 1, 1, 1, 2, 3, 4, 5);
        when(setups.get(anyString(), anyString())).thenReturn(new SchoolSetup(List.of(), List.of(), List.of()));
        when(setups.get("t", SchoolSetupCache.COMPANY)).thenReturn(SchoolSetup.of(List.of(company), List.of(), List.of()));
        EducationUnit root = mock(EducationUnit.class);
        when(root.getId()).thenReturn("root");
        when(units.findByTenantIdOrderByNameAsc("t")).thenReturn(List.of(root));
        when(periods.readMany(eq("t"), any(), any(), any())).thenReturn(Optional.empty());

        assertThat(resolver.schoolOf("t", "u")).isEmpty();
        assertThat(resolver.schoolsOf("t", List.of("u"), LocalDate.of(2026, 12, 1))).isEmpty();

        when(periods.readMany(eq("t"), any(), any(), any())).thenReturn(Optional.of(Map.of()));
        assertThat(resolver.schoolOf("t", "u")).contains("root");
        assertThat(resolver.schoolsOf("t", List.of("u"), LocalDate.of(2026, 12, 1))).containsEntry("u", "root");
    }

    private static TeacherPeriod period(String school) {
        return new TeacherPeriod(Instant.EPOCH, Instant.EPOCH, "6A1", "Toán", null, "e", "c", "s", school, null, 1, 1, "MAIN");
    }

    /** Edited at 09:00 after someone punched: the old row runs until midnight, its replacement from tomorrow. */
    @Test
    void anEditedShiftKeepsTheDayItWasEditedOnWhenSomeoneHadPunched() {
        TkShift old = shift(null, 11, 1, 1, 2, 3, 4, 5);
        TkShift edited = shift(null, 12, 9, 1, 2, 3, 4, 5); // Wednesday
        old.setDeactivatedAt(Instant.parse("2026-12-09T17:00:00Z")); // midnight that ends 09/12 in Vietnam
        List<TkShift> shifts = List.of(old, edited);

        assertThat(ShiftRules.shiftOn(shifts, LocalDate.of(2026, 12, 9))).contains(old);
        assertThat(ShiftRules.shiftOn(shifts, LocalDate.of(2026, 12, 10))).contains(edited);

        old.setDeactivatedAt(Instant.parse("2026-12-09T02:00:00Z")); // nobody had punched: in effect at once
        assertThat(ShiftRules.shiftOn(shifts, LocalDate.of(2026, 12, 9))).contains(edited);
    }
}
