package com.erg.ergspringboot.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LmsNotificationProjection;
import com.erg.ergspringboot.lms.LmsNotificationProjection.DueAssignment;
import com.erg.ergspringboot.lms.LmsNotificationProjection.HandIn;
import com.erg.ergspringboot.notifications.persistence.NotificationMessageEntity;
import com.erg.ergspringboot.notifications.persistence.NotificationMessageRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AssignmentDeadlineJobTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

    private final LmsNotificationProjection lms = mock(LmsNotificationProjection.class);
    private final LmsNotificationEventPublisher publisher = mock(LmsNotificationEventPublisher.class);
    private final NotificationMessageRepository messages = mock(NotificationMessageRepository.class);
    private final AssignmentDeadlineJob job =
            new AssignmentDeadlineJob(lms, publisher, messages, null, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void checksAssignmentsDueFiveMinutesToOneDayAgo() {
        when(lms.openAssignmentsDueBetween(any(), any())).thenReturn(List.of());

        job.notifyPassedDeadlines();

        OffsetDateTime to = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC).minusMinutes(5);
        verify(lms).openAssignmentsDueBetween(to.minusHours(24), to);
    }

    @Test
    void notifiesTheAssigningTeacherOnlyWhenSomeoneIsMissing() {
        when(lms.openAssignmentsDueBetween(any(), any())).thenReturn(List.of(
                due("erg", "a-missing"), due("erg", "a-complete"), due("erg", "a-empty")));
        when(lms.handIns(eq("erg"), any())).thenReturn(Map.of(
                "a-missing", new HandIn(30, 27),
                "a-complete", new HandIn(30, 30)));

        int sent = job.notifyPassedDeadlines();

        assertThat(sent).isEqualTo(1);
        verify(publisher).assignmentDeadlinePassed("erg", "a-missing", "Bai a-missing", "class-1", "teacher-1", 3, 30);
        verify(publisher, never()).assignmentDeadlinePassed(anyString(), eq("a-complete"), anyString(), anyString(),
                anyString(), anyLong(), anyLong());
        verify(publisher, never()).assignmentDeadlinePassed(anyString(), eq("a-empty"), anyString(), anyString(),
                anyString(), anyLong(), anyLong());
    }

    @Test
    void anAssignmentAlreadyNotifiedIsNeitherRecountedNorSentAgain() {
        when(lms.openAssignmentsDueBetween(any(), any())).thenReturn(List.of(due("erg", "a-1"), due("erg", "a-2")));
        NotificationMessageEntity stored = new NotificationMessageEntity();
        stored.setDedupeKey(AssignmentDeadlineJob.dedupeKey("a-1"));
        when(messages.findByTenantIdAndDedupeKeyIn(eq("erg"), any())).thenReturn(List.of(stored));
        when(lms.handIns(eq("erg"), any())).thenReturn(Map.of("a-2", new HandIn(10, 1)));

        job.notifyPassedDeadlines();

        verify(lms).handIns("erg", List.of("a-2"));
        verify(publisher, never()).assignmentDeadlinePassed(anyString(), eq("a-1"), anyString(), anyString(),
                anyString(), anyLong(), anyLong());
        verify(publisher).assignmentDeadlinePassed("erg", "a-2", "Bai a-2", "class-1", "teacher-1", 9, 10);
    }

    @Test
    void oneFailingAssignmentDoesNotStopTheOthers() {
        when(lms.openAssignmentsDueBetween(any(), any())).thenReturn(List.of(due("erg", "a-1"), due("erg", "a-2")));
        when(lms.handIns(eq("erg"), any())).thenReturn(Map.of("a-1", new HandIn(2, 0), "a-2", new HandIn(2, 1)));
        doThrow(new IllegalStateException("fk")).when(publisher)
                .assignmentDeadlinePassed(anyString(), eq("a-1"), anyString(), anyString(), anyString(), anyLong(), anyLong());

        assertThat(job.notifyPassedDeadlines()).isEqualTo(1);
        verify(publisher).assignmentDeadlinePassed("erg", "a-2", "Bai a-2", "class-1", "teacher-1", 1, 2);
    }

    private static DueAssignment due(String tenant, String id) {
        return new DueAssignment(tenant, id, "Bai " + id, "class-1", "teacher-1");
    }
}
