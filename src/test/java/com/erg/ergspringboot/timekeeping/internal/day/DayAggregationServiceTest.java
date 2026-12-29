package com.erg.ergspringboot.timekeeping.internal.day;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.calendar.TeacherPeriod;
import com.erg.ergspringboot.calendar.TeachingPeriodReadPort;
import com.erg.ergspringboot.timekeeping.DayPart;
import com.erg.ergspringboot.timekeeping.DayStatus;
import com.erg.ergspringboot.timekeeping.HolidayPayMode;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.request.LeaveBalanceService;
import com.erg.ergspringboot.timekeeping.internal.schedule.SaturdayModeResolver;
import com.erg.ergspringboot.timekeeping.LeaveKind;
import com.erg.ergspringboot.timekeeping.Missing;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.RequestStatus;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import java.time.YearMonth;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkHoliday;
import com.erg.ergspringboot.timekeeping.persistence.TkHolidayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DayAggregationServiceTest {

    private static final String T = "tenant-a";
    private static final String U = "teacher-1";
    private static final String U2 = "teacher-2";
    private static final String SCHOOL = "school-1";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 12); // Thursday
    private static final Instant NEXT_MORNING = Instant.parse("2026-11-13T02:00:00Z");

    private final TkPunchRepository punches = mock(TkPunchRepository.class);
    private final TkDayRepository days = mock(TkDayRepository.class);
    private final TkHolidayRepository holidays = mock(TkHolidayRepository.class);
    private final TkRequestRepository requests = mock(TkRequestRepository.class);
    private final WorkContextResolver context = mock(WorkContextResolver.class);
    private final CalendarReadPort calendar = mock(CalendarReadPort.class);
    private final TeachingPeriodReadPort bulkCalendar = mock(TeachingPeriodReadPort.class);
    private final UserRepository users = mock(UserRepository.class);
    private final SaturdayModeResolver saturdays = mock(SaturdayModeResolver.class);
    private final LeaveBalanceService balances = mock(LeaveBalanceService.class);
    private final TkShift shift = shift();

    @BeforeEach
    void wire() {
        when(context.schoolOf(eq(T), eq(U), any())).thenReturn(Optional.of(SCHOOL));
        when(context.shiftFor(eq(T), eq(SCHOOL), any())).thenReturn(Optional.of(shift));
        when(context.policyFor(eq(T), eq(SCHOOL), any())).thenReturn(new TkPolicy());
        when(days.findByTenantIdAndUserIdAndWorkDate(any(), any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void approvedAnnualLeaveIsLeaveWithZeroUnitsAndPaidKind() {
        approved(leave(LeaveKind.ANNUAL, DayPart.FULL));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.LEAVE);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("0");
        assertThat(day.getLeaveKind()).isEqualTo(LeaveKind.ANNUAL);
    }

    @Test
    void recomputeTakesThePerUserDayLockBeforeReadingAnything() {
        recompute();

        var order = org.mockito.Mockito.inOrder(requests, punches);
        order.verify(requests).advisoryLock("tk-day:" + T + ":" + U + ":" + DAY);
        order.verify(punches).findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(T, U, DAY);
    }

    @Test
    void approvedUnpaidLeaveIsLeaveNotAbsent() {
        approved(leave(LeaveKind.UNPAID, DayPart.FULL));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.LEAVE);
        assertThat(day.getLeaveKind()).isEqualTo(LeaveKind.UNPAID);
    }

    @Test
    void sickLeaveIsSick() {
        approved(leave(LeaveKind.SICK, DayPart.FULL));

        assertThat(recompute().getStatus()).isEqualTo(DayStatus.SICK);
    }

    @Test
    void businessTripIsOneUnit() {
        TkRequest trip = request(RequestType.BUSINESS);
        approved(trip);

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.BUSINESS);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("1.0");
    }

    @Test
    void halfDayLeaveIsHalfWithHalfAUnitEvenWhenPunched() {
        approved(leave(LeaveKind.ANNUAL, DayPart.AM));
        punched(punch(PunchDirection.IN, "2026-11-12T05:00:00Z"), punch(PunchDirection.OUT, "2026-11-12T08:00:00Z"));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.HALF);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("0.5");
        assertThat(day.getWorkUnits().scale()).isEqualTo(2);
    }

    // B11 (2.6 point 4): a paid day off is 1 công (was 0), and a real punch on it is worked out as a working day.
    @Test
    void paidHolidayIsOneCongAndBeatsLeaveWhenNobodyPunched() {
        when(holidays.findForSchool(T, SCHOOL, DAY, DAY)).thenReturn(List.of(holiday(null)));
        approved(leave(LeaveKind.ANNUAL, DayPart.FULL));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.HOLIDAY);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("1");
        assertThat(day.getLeaveKind()).isNull();
    }

    @Test
    void aPunchOnAHolidayIsWorkedOutLikeAWorkingDay() {
        when(holidays.findForSchool(T, SCHOOL, DAY, DAY)).thenReturn(List.of(holiday(null)));
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(PunchDirection.OUT, "2026-11-12T04:35:00Z"));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.FULL);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("1");
    }

    @Test
    void holidayOnADayWithoutAShiftStaysZeroCong() {
        when(holidays.findForSchool(T, SCHOOL, DAY, DAY)).thenReturn(List.of(holiday(null)));
        when(context.shiftFor(eq(T), eq(SCHOOL), any())).thenReturn(Optional.empty());

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.HOLIDAY);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("0");
    }

    @Test
    void unpaidDayOffIsKlWithZeroCong() {
        when(holidays.findForSchool(T, SCHOOL, DAY, DAY)).thenReturn(List.of(holiday(null, HolidayPayMode.UNPAID)));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.UNPAID_OFF);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("0");
    }

    @Test
    void annualLeaveDayOffIsPWhileTheBalanceLastsThenKl() {
        when(holidays.findForSchool(T, SCHOOL, DAY, DAY)).thenReturn(List.of(holiday(null, HolidayPayMode.ANNUAL_LEAVE)));
        when(balances.chargedAnnualHolidays(T, U, 2026)).thenReturn(java.util.Set.of(DAY));

        TkDay covered = recompute();

        assertThat(covered.getStatus()).isEqualTo(DayStatus.LEAVE);
        assertThat(covered.getLeaveKind()).isEqualTo(LeaveKind.ANNUAL);
        assertThat(covered.getWorkUnits()).isEqualByComparingTo("0");

        org.mockito.Mockito.clearInvocations(days);
        when(balances.chargedAnnualHolidays(T, U, 2026)).thenReturn(java.util.Set.of());
        assertThat(recompute().getStatus()).isEqualTo(DayStatus.UNPAID_OFF);
    }

    @Test
    void weekdayWithoutShiftIsOff() {
        when(context.shiftFor(eq(T), eq(SCHOOL), any())).thenReturn(Optional.empty());
        approved(leave(LeaveKind.ANNUAL, DayPart.FULL));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.OFF);
        assertThat(day.getShiftId()).isNull();
    }

    @Test
    void approvedExplanationProposedOutTurnsMissingOutIntoFull() {
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"));
        TkRequest explanation = request(RequestType.EXPLANATION);
        explanation.setFromDate(null);
        explanation.setToDate(null);
        explanation.setWorkDate(DAY);
        explanation.setExplanationReason(com.erg.ergspringboot.timekeeping.ExplanationReason.FORGOT);
        explanation.setProposedOut(LocalTime.of(11, 30));
        approved(explanation);

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.FULL);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("1.0");
        assertThat(day.getMissing()).isNull();
    }

    @Test // erg-system#583
    void anApprovedLateExplanationClearsOnlyTheSideItCovers() {
        punched(punch(PunchDirection.IN, "2026-11-12T01:10:00Z"), punch(PunchDirection.OUT, "2026-11-12T03:30:00Z"));
        TkDay before = recompute();
        assertThat(before.getStatus()).isEqualTo(DayStatus.LATE_EARLY);
        int late = before.getLateMinutes();
        int early = before.getEarlyMinutes();
        assertThat(late).isPositive();
        assertThat(early).isPositive();
        int both = before.getDeductMinutes();

        TkRequest explanation = request(RequestType.EXPLANATION);
        explanation.setFromDate(null);
        explanation.setToDate(null);
        explanation.setWorkDate(DAY);
        explanation.setProposedIn(LocalTime.of(8, 10));
        approved(explanation);
        TkDay lateExplained = recompute();
        assertThat(lateExplained.getDeductMinutes()).isPositive().isLessThan(both);
        assertThat(lateExplained.getLateMinutes()).isEqualTo(late);

        explanation.setProposedOut(LocalTime.of(10, 30));
        TkDay bothExplained = recompute();
        assertThat(bothExplained.getDeductMinutes()).isZero();
        assertThat(bothExplained.getEarlyMinutes()).isEqualTo(early);
    }

    @Test
    void aLateExplanationNeverStandsInForAMissingPunch() {
        punched(punch(PunchDirection.IN, "2026-11-12T01:10:00Z"));
        TkRequest explanation = request(RequestType.EXPLANATION);
        explanation.setFromDate(null);
        explanation.setToDate(null);
        explanation.setWorkDate(DAY);
        explanation.setProposedIn(LocalTime.of(8, 10));
        explanation.setProposedOut(LocalTime.of(10, 30));
        approved(explanation);

        assertThat(recompute().getMissing()).isEqualTo(Missing.OUT);
    }

    @Test
    void withoutTheExplanationTheSameDayIsMissingOut() {
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.MISSING_PUNCH);
        assertThat(day.getMissing()).isEqualTo(Missing.OUT);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("0");
    }

    @Test
    void periodsAreTheTeachersPeriodsOfTheDay() {
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(PunchDirection.OUT, "2026-11-12T04:31:00Z"));
        when(calendar.teacherPeriods(T, U, DAY, DAY)).thenReturn(List.of(period(1), period(2)));

        TkDay day = recompute();

        assertThat(day.getPeriods()).isEqualTo(2);
        assertThat(day.getStatus()).isEqualTo(DayStatus.FULL);
        assertThat(day.getInPunchId()).isEqualTo("p-IN");
        assertThat(day.getOutPunchId()).isEqualTo("p-OUT");
    }

    @Test
    void periodsTaughtAtAnotherSchoolAreNotThisSchoolsDay() { // BUG-133
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(PunchDirection.OUT, "2026-11-12T04:31:00Z"));
        TeacherPeriod here = period(1);
        TeacherPeriod elsewhere = new TeacherPeriod(here.start().plusSeconds(7200), here.end().plusSeconds(7200), "8B", "Toán",
                "P301", "e2", "c2", "s1", "school-2", null, 3, 2, "MAIN");
        when(calendar.teacherPeriods(T, U, DAY, DAY)).thenReturn(List.of(here, elsewhere));

        assertThat(recompute().getPeriods()).isEqualTo(1);
    }

    @Test
    void aDoublePeriodCountsAsTwoLikeTheTeachingSheet() {
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(PunchDirection.OUT, "2026-11-12T04:31:00Z"));
        TeacherPeriod single = period(1);
        TeacherPeriod doubled = new TeacherPeriod(single.start(), single.end().plusSeconds(2700), "7A", "Toán", "P201",
                "e1", "c1", "s1", SCHOOL, null, 1, 2, "MAIN");
        when(calendar.teacherPeriods(T, U, DAY, DAY)).thenReturn(List.of(doubled, period(3)));

        assertThat(recompute().getPeriods()).isEqualTo(3);
    }

    @Test
    void lockedPeriodIsNotRewrittenUnlessExplicitlyAsked() {
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"));
        when(context.isLocked(T, SCHOOL, DAY)).thenReturn(true);

        service(NEXT_MORNING).recompute(T, U, DAY);
        verify(days, never()).save(any());

        service(NEXT_MORNING).recompute(T, U, DAY, true);
        verify(days).save(any());
    }

    @Test
    void openDayWithoutPunchOrRequestWritesNothingAndDropsAStaleRow() {
        TkDay stale = new TkDay();
        when(days.findByTenantIdAndUserIdAndWorkDate(T, U, DAY)).thenReturn(Optional.of(stale));

        service(Instant.parse("2026-11-12T01:00:00Z")).recompute(T, U, DAY);

        verify(days, never()).save(any());
        verify(days).delete(stale);
    }

    @Test
    void existingRowIsUpdatedNotDuplicated() {
        TkDay existing = new TkDay();
        existing.setId("day-1");
        existing.setLeaveKind(LeaveKind.ANNUAL);
        when(days.findByTenantIdAndUserIdAndWorkDate(T, U, DAY)).thenReturn(Optional.of(existing));
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(PunchDirection.OUT, "2026-11-12T04:31:00Z"));

        TkDay day = recompute();

        assertThat(day).isSameAs(existing);
        assertThat(day.getLeaveKind()).isNull();
    }

    // ---- daily close (bulk) ----

    @Test
    void closingAMonthIsRefusedWhenACandidatesSchoolCouldNotBeRead() {
        LocalDate last = LocalDate.of(2026, 11, 30);
        when(users.findActiveUserIdsHoldingPermission(eq(T), eq("timekeeping.self"), any())).thenReturn(List.of(U, U2));
        when(context.companyRuleOn(T, last)).thenReturn(true);
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(Map.of(U, SCHOOL)); // U2: the read failed

        assertThatThrownBy(() -> service(NEXT_MORNING).closeMonth(T, SCHOOL, YearMonth.of(2026, 11)))
                .isInstanceOfSatisfying(TimekeepingException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("CALENDAR_UNAVAILABLE");
                    assertThat(e.getMessage())
                            .isEqualTo("Chưa đọc được lịch dạy nên chưa chốt được kỳ công, thử lại sau ít phút");
                });
        org.mockito.Mockito.verify(days, org.mockito.Mockito.never()).saveAll(any());
    }

    @Test
    void closeMarksNoPunchNoRequestAsAbsentAndPunchedDaysFromThePunches() {
        when(users.findActiveUserIdsHoldingPermission(T, "timekeeping.self", DAY)).thenReturn(List.of(U, U2));
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(Map.of(U, SCHOOL, U2, SCHOOL));
        when(punches.findByTenantIdAndWorkDateOrderByServerTimeAscCodeAsc(T, DAY)).thenReturn(List.of(
                punch(U2, PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(U2, PunchDirection.OUT, "2026-11-12T04:31:00Z")));

        Map<String, TkDay> rows = close();

        assertThat(rows.get(U).getStatus()).isEqualTo(DayStatus.ABSENT_UNPAID);
        assertThat(rows.get(U).getWorkUnits()).isEqualByComparingTo("0");
        assertThat(rows.get(U).getMissing()).isNull();
        assertThat(rows.get(U2).getStatus()).isEqualTo(DayStatus.FULL);
    }

    @Test
    void closeAppliesTenantWideHolidaysButNotAnotherSchoolsHoliday() {
        when(users.findActiveUserIdsHoldingPermission(T, "timekeeping.self", DAY)).thenReturn(List.of(U, U2));
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(Map.of(U, SCHOOL, U2, "school-2"));
        when(context.shiftFor(eq(T), eq("school-2"), any())).thenReturn(Optional.of(shift));
        when(context.policyFor(eq(T), eq("school-2"), any())).thenReturn(new TkPolicy());
        when(holidays.findByTenantIdAndHolidayDate(T, DAY)).thenReturn(List.of(holiday("school-2")));

        Map<String, TkDay> rows = close();

        assertThat(rows.get(U).getStatus()).isEqualTo(DayStatus.ABSENT_UNPAID);
        assertThat(rows.get(U2).getStatus()).isEqualTo(DayStatus.HOLIDAY);

        when(holidays.findByTenantIdAndHolidayDate(T, DAY)).thenReturn(List.of(holiday(null)));
        rows = close();
        assertThat(rows.get(U).getStatus()).isEqualTo(DayStatus.HOLIDAY);
    }

    @Test
    void closeSkipsALockedSchoolAndOneFailingPersonDoesNotStopTheOthers() {
        when(users.findActiveUserIdsHoldingPermission(T, "timekeeping.self", DAY))
                .thenReturn(List.of(U, U2, "teacher-3", "teacher-4"));
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(
                Map.of(U, SCHOOL, U2, SCHOOL, "teacher-3", "school-locked", "teacher-4", "school-bad"));
        when(context.isLocked(T, "school-locked", DAY)).thenReturn(true);
        when(context.shiftFor(T, "school-bad", DAY)).thenThrow(new IllegalStateException("bad shift config"));

        Map<String, TkDay> rows = close();

        assertThat(rows).containsOnlyKeys(U, U2);
    }

    @Test
    void calendarFailureStillWritesTheDayAndKeepsThePreviousPeriods() {
        TkDay existing = new TkDay();
        existing.setPeriods(3);
        when(days.findByTenantIdAndUserIdAndWorkDate(T, U, DAY)).thenReturn(Optional.of(existing));
        punched(punch(PunchDirection.IN, "2026-11-12T00:25:00Z"), punch(PunchDirection.OUT, "2026-11-12T04:31:00Z"));
        when(calendar.teacherPeriods(T, U, DAY, DAY)).thenThrow(new IllegalStateException("calendar down"));

        TkDay day = recompute();

        assertThat(day.getStatus()).isEqualTo(DayStatus.FULL);
        assertThat(day.getWorkUnits()).isEqualByComparingTo("1.0");
        assertThat(day.getPeriods()).isEqualTo(3);
    }

    @Test
    void closeWritesTheDayWithZeroPeriodsWhenTheCalendarFailsForANewRow() {
        when(users.findActiveUserIdsHoldingPermission(T, "timekeeping.self", DAY)).thenReturn(List.of(U));
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(Map.of(U, SCHOOL));
        when(bulkCalendar.teacherPeriods(eq(T), anyCollection(), eq(DAY), eq(DAY)))
                .thenThrow(new IllegalStateException("calendar down"));

        TkDay day = close().get(U);

        assertThat(day.getStatus()).isEqualTo(DayStatus.ABSENT_UNPAID);
        assertThat(day.getPeriods()).isZero();
    }

    @Test
    void closeUsesApprovedRequestsLoadedOnceForTheTenant() {
        when(users.findActiveUserIdsHoldingPermission(T, "timekeeping.self", DAY)).thenReturn(List.of(U, U2));
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(Map.of(U, SCHOOL, U2, SCHOOL));
        TkRequest sick = leave(LeaveKind.SICK, DayPart.FULL);
        when(requests.findApprovedOn(T, DAY)).thenReturn(List.of(sick));

        Map<String, TkDay> rows = close();

        assertThat(rows.get(U).getStatus()).isEqualTo(DayStatus.SICK);
        assertThat(rows.get(U2).getStatus()).isEqualTo(DayStatus.ABSENT_UNPAID);
        verify(requests, never()).findApprovedOnForUser(any(), any(), any());
    }

    @Test
    void closeReadsThePeriodsOfEveryoneInOneCalendarQuery() {
        when(users.findActiveUserIdsHoldingPermission(T, "timekeeping.self", DAY)).thenReturn(List.of(U, U2));
        when(context.schoolsOf(eq(T), anyCollection(), any())).thenReturn(Map.of(U, SCHOOL, U2, SCHOOL));
        when(bulkCalendar.teacherPeriods(eq(T), anyCollection(), eq(DAY), eq(DAY)))
                .thenReturn(Map.of(U, List.of(period(1), period(2))));

        Map<String, TkDay> rows = close();

        assertThat(rows.get(U).getPeriods()).isEqualTo(2);
        assertThat(rows.get(U2).getPeriods()).isZero();
        verify(bulkCalendar).teacherPeriods(eq(T), anyCollection(), eq(DAY), eq(DAY));
        verify(calendar, never()).teacherPeriods(any(), any(), any(), any());
    }

    @Test
    void approvalRebuildsOnlyDaysTheSchoolHasAShiftOnAndReadsThePeriodsOnce() {
        LocalDate friday = DAY.plusDays(1);
        LocalDate sunday = DAY.plusDays(3);
        when(context.shiftsOf(T, SCHOOL)).thenReturn(List.of(shift()));
        when(punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(any(), any(), any())).thenReturn(List.of());
        when(punches.findByTenantIdAndUserIdAndWorkDateBetweenOrderByServerTimeAscCodeAsc(T, U, DAY, sunday))
                .thenReturn(List.of());
        when(requests.findApprovedOnForUser(any(), any(), any())).thenReturn(List.of());
        when(bulkCalendar.teacherPeriods(any(), anyCollection(), any(), any())).thenReturn(Map.of());

        service(Instant.parse("2026-11-16T02:00:00Z")).recomputeDays(T, U, List.of(DAY, friday, DAY.plusDays(2), sunday),
                Optional.of(List.of(period(1))));

        // Thursday and Friday have a shift; Saturday and Sunday have none and no punch, so they are not rebuilt
        verify(days, org.mockito.Mockito.times(2)).save(any(TkDay.class));
        verify(calendar, never()).teacherPeriods(any(), any(), any(), any());
    }

    // ---- helpers ----

    private TkDay recompute() {
        service(NEXT_MORNING).recompute(T, U, DAY);
        ArgumentCaptor<TkDay> saved = ArgumentCaptor.forClass(TkDay.class);
        verify(days, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
        TkDay day = saved.getValue(); // the newest, when a test recomputes twice
        assertThat(day.getTenantId()).isEqualTo(T);
        assertThat(day.getUserId()).isEqualTo(U);
        assertThat(day.getWorkDate()).isEqualTo(DAY);
        assertThat(day.getSchoolId()).isEqualTo(SCHOOL);
        return day;
    }

    @SuppressWarnings("unchecked")
    private Map<String, TkDay> close() {
        ArgumentCaptor<List<TkDay>> saved = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.clearInvocations(days);
        service(NEXT_MORNING).closeDay(T, DAY);
        verify(days).saveAll(saved.capture());
        Map<String, TkDay> byUser = new java.util.HashMap<>();
        saved.getValue().forEach(d -> byUser.put(d.getUserId(), d));
        return byUser;
    }

    private DayAggregationService service(Instant now) {
        return new DayAggregationService(punches, days, holidays, requests, context,
                new TeacherPeriodReader(calendar, bulkCalendar, mock(PlatformTransactionManager.class)), users,
                saturdays, balances, Clock.fixed(now, ZoneOffset.UTC), mock(PlatformTransactionManager.class));
    }

    private void approved(TkRequest... approvedRequests) {
        when(requests.findApprovedOnForUser(T, U, DAY)).thenReturn(List.of(approvedRequests));
    }

    private void punched(TkPunch... dayPunches) {
        when(punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(T, U, DAY))
                .thenReturn(new ArrayList<>(List.of(dayPunches)));
    }

    private static TkRequest leave(LeaveKind kind, DayPart part) {
        TkRequest r = request(RequestType.LEAVE);
        r.setLeaveKind(kind);
        r.setPart(part);
        return r;
    }

    private static TkRequest request(RequestType type) {
        TkRequest r = new TkRequest();
        r.setTenantId(T);
        r.setUserId(U);
        r.setSchoolId(SCHOOL);
        r.setType(type);
        r.setFromDate(DAY);
        r.setToDate(DAY);
        r.setStatus(RequestStatus.APPROVED);
        return r;
    }

    private static TkPunch punch(PunchDirection direction, String at) {
        return punch(U, direction, at);
    }

    private static TkPunch punch(String userId, PunchDirection direction, String at) {
        TkPunch p = new TkPunch();
        p.setId("p-" + direction);
        p.setTenantId(T);
        p.setUserId(userId);
        p.setSchoolId(SCHOOL);
        p.setShiftId("shift-1");
        p.setWorkDate(DAY);
        p.setDirection(direction);
        p.setServerTime(Instant.parse(at));
        p.setStatus(PunchStatus.VALID);
        return p;
    }

    private static TkHoliday holiday(String schoolId) {
        return holiday(schoolId, HolidayPayMode.PAID);
    }

    private static TkHoliday holiday(String schoolId, HolidayPayMode pay) {
        TkHoliday h = new TkHoliday();
        h.setPayMode(pay);
        h.setTenantId(T);
        h.setSchoolId(schoolId);
        h.setHolidayDate(DAY);
        h.setName("Lễ");
        return h;
    }

    private static TeacherPeriod period(int n) {
        Instant start = Instant.parse("2026-11-12T01:00:00Z").plusSeconds(n * 3600L);
        return new TeacherPeriod(start, start.plusSeconds(2700), "7A", "Toán", "P20" + n);
    }

    private static TkShift shift() {
        TkShift s = new TkShift();
        s.setId("shift-1");
        s.setTenantId(T);
        s.setSchoolId(SCHOOL);
        s.setName("Ca sáng");
        s.setStartTime(LocalTime.of(7, 30));
        s.setEndTime(LocalTime.of(11, 30));
        s.setWorkUnits(new BigDecimal("1.0"));
        s.setWeekdays(new Integer[] {1, 2, 3, 4, 5});
        return s;
    }
}
