package com.erg.ergspringboot.timekeeping.internal.punch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What the database test (PunchReminderIT) cannot show: one tenant failing, and nights that read nobody. */
class PunchReminderJobTest {

    private final TkShiftRepository shifts = mock(TkShiftRepository.class);
    private final WorkContextResolver context = mock(WorkContextResolver.class);
    private final UserRepository users = mock(UserRepository.class);

    @Test
    void oneTenantFailingDoesNotStopTheNext() {
        when(shifts.findTenantIds()).thenReturn(List.of("a", "b"));
        when(context.tenantShifts("a")).thenThrow(new IllegalStateException("boom"));
        when(context.tenantShifts("b")).thenReturn(List.of());

        assertThat(job("2026-11-12T02:00:00Z").remindDue()).isZero();

        verify(context).tenantShifts("b");
    }

    @Test
    void beforeAnyShiftStartsNobodyIsRead() {
        TkShift shift = new TkShift();
        shift.setStartTime(LocalTime.of(8, 0));
        shift.setEndTime(LocalTime.of(17, 0));
        shift.setWeekdays(new Integer[] {1, 2, 3, 4, 5});
        when(shifts.findTenantIds()).thenReturn(List.of("a"));
        when(context.tenantShifts("a")).thenReturn(List.of(shift));

        // 02:00 on Thursday, then noon on Sunday, in Vietnam
        assertThat(job("2026-11-11T19:00:00Z").remindDue()).isZero();
        assertThat(job("2026-11-15T05:00:00Z").remindDue()).isZero();

        verifyNoInteractions(users);
    }

    private PunchReminderJob job(String now) {
        return new PunchReminderJob(shifts, mock(TkPunchRepository.class), mock(TkRequestRepository.class), users,
                context, mock(PunchReminders.class), mock(NotificationAdminOperations.class), null,
                Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
    }
}
