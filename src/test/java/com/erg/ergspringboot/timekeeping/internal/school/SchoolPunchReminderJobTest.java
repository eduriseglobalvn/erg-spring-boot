package com.erg.ergspringboot.timekeeping.internal.school;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment.Slot;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignmentRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchoolPunchReminderJobTest {

    @Test
    void oneFailingTenantDoesNotStopTheNextOnesReminder() {
        Instant start = Instant.parse("2026-11-12T07:00:00Z"); // Thursday 14:00 in Vietnam
        LocalDate date = LocalDate.of(2026, 11, 12);
        TkSchoolAssignment row = new TkSchoolAssignment();
        row.setUserId("u1");
        row.setSchoolId("s1");
        row.setCreatedAt(OffsetDateTime.parse("2026-11-01T00:00:00Z"));
        row.setSlots(List.of(new Slot("4-PM-6", 4, 6, 2, "14:00", "15:30", "6A1", "Tin học")));
        var assignments = mock(TkSchoolAssignmentRepository.class);
        var users = mock(UserRepository.class);
        var days = mock(SchoolDays.class);
        var context = mock(WorkContextResolver.class);
        var notifications = mock(NotificationAdminOperations.class);
        when(assignments.findTenantIdsRunningOn(date)).thenReturn(List.of("broken", "good"));
        when(users.findActiveUserIdsHoldingPermission(eq("broken"), anyString(), any()))
                .thenThrow(new IllegalStateException("down"));
        when(users.findActiveUserIdsHoldingPermission(eq("good"), anyString(), any())).thenReturn(List.of("u1"));
        when(assignments.findByTenantIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual("good", date, date))
                .thenReturn(List.of(row));
        SchoolDay.Times times = new SchoolDay.Times(60, 30, 60);
        when(days.times("good", date)).thenReturn(times);
        when(days.on(eq("good"), eq(date), any(), any()))
                .thenReturn(List.of(new SchoolDay(row, date, start, start.plusSeconds(5400), false, times)));
        when(context.activeSites("good", "s1")).thenReturn(List.of(new TkSite()));
        var job = new SchoolPunchReminderJob(assignments, mock(TkSchoolPunchRepository.class), days,
                mock(TeacherPeriodReader.class), context, users, notifications, null,
                Clock.fixed(start, ZoneId.of("Asia/Ho_Chi_Minh")));

        assertThat(job.remindDue()).isEqualTo(1);
        verify(notifications).send(eq("good"), eq("system"), any());
    }
}
