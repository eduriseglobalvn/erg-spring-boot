package com.erg.ergspringboot.timekeeping.internal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.SaturdayMode;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders.Due;
import com.erg.ergspringboot.timekeeping.persistence.TkHoliday;
import com.erg.ergspringboot.timekeeping.persistence.TkHolidayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class PunchRemindersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);
    private static final LocalDate SATURDAY = LocalDate.of(2027, 1, 2);

    private final TkHolidayRepository holidays = mock(TkHolidayRepository.class);
    private final SaturdayModeResolver saturdays = mock(SaturdayModeResolver.class);
    private final PunchReminders reminders = new PunchReminders(holidays, saturdays);

    /** Company shift 08:00-17:00, reminders 60/120 minutes, OUT closing at 24:00. */
    @ParameterizedTest
    @CsvSource({
            "false, false, 08:59, ,",
            "false, false, 09:00, IN, 09:00",
            "false, false, 16:59, IN, 09:00",
            "false, false, 17:01, ,",
            "true,  false, 09:00, ,",
            "true,  false, 18:59, ,",
            "true,  false, 19:00, OUT, 19:00",
            "true,  false, 23:30, OUT, 19:00",
            "true,  true,  19:00, ,",
            "false, true,  19:00, ,",
    })
    void remindsTheMissingPunchFromItsTimeUntilPunchingCloses(boolean in, boolean out, LocalTime now,
            PunchDirection direction, LocalTime at) {
        assertThat(due(MONDAY, shift(null, "08:00", "17:00"), in, out, now))
                .isEqualTo(direction == null ? Optional.empty() : Optional.of(new Due(direction, MONDAY.atTime(at))));
    }

    @Test
    void saturdayShiftRemindsOutAtTwo() {
        TkShift morning = shift(null, "08:00", "12:00");
        assertThat(due(SATURDAY, morning, true, false, LocalTime.of(13, 59))).isEmpty();
        assertThat(due(SATURDAY, morning, true, false, LocalTime.of(14, 0)))
                .contains(new Due(PunchDirection.OUT, SATURDAY.atTime(14, 0)));
    }

    @Test
    void aReminderFallingAfterPunchingClosesMovesToThirtyMinutesBefore() {
        // a school's own shift closes OUT 60 minutes after its end, before the 120-minute reminder
        TkShift school = shift("school-1", "08:00", "17:00");
        assertThat(due(MONDAY, school, true, false, LocalTime.of(17, 29))).isEmpty();
        assertThat(due(MONDAY, school, true, false, LocalTime.of(17, 30)))
                .contains(new Due(PunchDirection.OUT, MONDAY.atTime(17, 30)));
        assertThat(due(MONDAY, school, true, false, LocalTime.of(18, 1))).isEmpty();
        assertThat(due(MONDAY, shift(null, "08:00", "09:00"), false, false, LocalTime.of(8, 30)))
                .contains(new Due(PunchDirection.IN, MONDAY.atTime(8, 30)));
    }

    @Test
    void theOutReminderNeverComesBeforeTheShiftEnds() {
        // OUT closes at 17:10: thirty minutes before that is still working time
        TkPolicy closesSoon = new TkPolicy();
        closesSoon.setOutClosesAtMin(17 * 60 + 10);
        TkShift shift = shift(null, "08:00", "17:00");
        assertThat(PunchReminders.due(shift, closesSoon, true, false, MONDAY.atTime(16, 59))).isEmpty();
        assertThat(PunchReminders.due(shift, closesSoon, true, false, MONDAY.atTime(17, 0)))
                .contains(new Due(PunchDirection.OUT, MONDAY.atTime(17, 0)));
    }

    @Test
    void aHolidayIsADayOff() {
        TkShift shift = shift(null, "08:00", "17:00");
        assertThat(reminders.dayOff("t", "school-1", MONDAY, shift)).isFalse();
        when(holidays.findForSchool("t", "school-1", MONDAY, MONDAY)).thenReturn(List.of(new TkHoliday()));
        assertThat(reminders.dayOff("t", "school-1", MONDAY, shift)).isTrue();
        assertThat(reminders.dayOff("t", "school-2", MONDAY, shift)).as("another school's holiday").isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = SaturdayMode.class, names = {"WFH", "PAID_OFF", "UNPAID_OFF"})
    void onlyASaturdaySetAsOffIsADayOff(SaturdayMode mode) {
        when(saturdays.modeOn("t", SATURDAY)).thenReturn(Optional.of(mode));
        assertThat(reminders.dayOff("t", "school-1", SATURDAY, shift(null, "08:00", "12:00")))
                .isEqualTo(mode != SaturdayMode.WFH);
    }

    private static Optional<Due> due(LocalDate date, TkShift shift, boolean in, boolean out, LocalTime now) {
        TkPolicy policy = new TkPolicy();
        policy.setInRemindAfterStartMin(60);
        policy.setOutRemindAfterEndMin(120);
        policy.setOutClosesAtMin(1440);
        return PunchReminders.due(shift, policy, in, out, date.atTime(now));
    }

    private static TkShift shift(String schoolId, String start, String end) {
        TkShift shift = new TkShift();
        shift.setSchoolId(schoolId);
        shift.setStartTime(LocalTime.parse(start));
        shift.setEndTime(LocalTime.parse(end));
        shift.setWeekdays(new Integer[] {1, 2, 3, 4, 5, 6});
        return shift;
    }
}
