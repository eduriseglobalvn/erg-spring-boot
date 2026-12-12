package com.erg.ergspringboot.notifications.internal;

import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LmsAssignmentCreated;
import com.erg.ergspringboot.lms.LmsAttemptSubmitted;
import com.erg.ergspringboot.lms.LmsNotificationProjection;
import com.erg.ergspringboot.lms.LmsNotificationProjection.AssignmentAudience;
import com.erg.ergspringboot.lms.LmsNotificationProjection.AssignmentSummary;
import com.erg.ergspringboot.lms.LmsNotificationProjection.Submitter;
import com.erg.ergspringboot.notifications.internal.LmsNotificationEventPublisher;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LmsLearningEventConsumerTest {

    private final LmsNotificationProjection lms = mock(LmsNotificationProjection.class);
    private final LmsNotificationEventPublisher publisher = mock(LmsNotificationEventPublisher.class);
    private final LmsLearningEventConsumer consumer = new LmsLearningEventConsumer(lms, publisher);
    private final AssignmentAudience audience =
            new AssignmentAudience("asg-1", "Bai 1", "class-1", "teacher-1", List.of("user-1", "user-2"));

    private final AssignmentSummary summary = new AssignmentSummary("asg-1", "Bai 1", "class-1", "teacher-1");

    @Test
    void assignmentCreatedNotifiesLinkedStudentsWithTheEventIdAsKey() {
        when(lms.assignmentAudience("erg", "asg-1")).thenReturn(Optional.of(audience));

        consumer.on(new LmsAssignmentCreated("assignment-created:asg-1", "erg", "asg-1", "teacher-1", OffsetDateTime.now()));

        verify(publisher).assignmentCreated("assignment-created:asg-1", "erg", "asg-1", "Bai 1", "class-1",
                List.of("user-1", "user-2"), "teacher-1");
    }

    @Test
    void deletedAssignmentIsSkipped() {
        when(lms.assignmentAudience("erg", "asg-1")).thenReturn(Optional.empty());

        consumer.on(new LmsAssignmentCreated("e", "erg", "asg-1", "teacher-1", OffsetDateTime.now()));

        verifyNoInteractions(publisher);
    }

    @Test
    void failedGradedAttemptAlsoRaisesLowScoreSupportForTheAssigningTeacher() {
        when(lms.assignmentSummary("erg", "asg-1")).thenReturn(Optional.of(summary));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(new Submitter("An", "user-9", "class-1", "3/1", "TH X")));

        consumer.on(submitted("submitted", false));

        // handed on as on time: the publisher sends it only to a teacher who switched that on
        verify(publisher).attemptSubmitted("attempt-submitted:att-1", "erg", "asg-1", "Bai 1", "att-1", "stu-1",
                student("user-9"), List.of("teacher-1"), false);
        // one key per student per assignment, so a redo below the pass mark is not announced again
        verify(publisher).supportNeededLowScore("low-score:asg-1:stu-1", "erg", "asg-1", "Bai 1",
                "att-1", "stu-1", "user-9", "An", 3.0, 10.0, List.of("teacher-1"));
    }

    @Test
    void provisionalNeedsReviewScoreIsNotReportedAsLowScore() {
        when(lms.assignmentSummary("erg", "asg-1")).thenReturn(Optional.of(summary));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(new Submitter("An", "user-9", "class-1", "3/1", "TH X")));

        consumer.on(submitted("needs_review", false));

        verify(publisher, never()).supportNeededLowScore(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString(), anyString(), anyDouble(), anyDouble(), any());
    }

    @Test
    void studentWithoutLoginAccountIsSentWithNoCreator() {
        when(lms.assignmentSummary("erg", "asg-1")).thenReturn(Optional.of(summary));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(new Submitter("An", null, "class-1", "3/1", "TH X")));

        consumer.on(new LmsAttemptSubmitted("attempt-submitted:att-1", "erg", "att-1", "asg-1", "stu-1", "submitted",
                9.0, 10.0, true, OffsetDateTime.now(), true));

        verify(publisher).attemptSubmitted("attempt-submitted:att-1", "erg", "asg-1", "Bai 1", "att-1", "stu-1",
                student(null), List.of("teacher-1"), true);
    }

    @Test
    void lateSubmissionIsForwardedWithTheLateFlag() {
        when(lms.assignmentSummary("erg", "asg-1")).thenReturn(Optional.of(summary));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(new Submitter("An", "user-9", "class-1", "3/1", "TH X")));

        consumer.on(new LmsAttemptSubmitted("attempt-submitted:att-1", "erg", "att-1", "asg-1", "stu-1", "submitted",
                9.0, 10.0, true, OffsetDateTime.now(), true));

        verify(publisher).attemptSubmitted("attempt-submitted:att-1", "erg", "asg-1", "Bai 1", "att-1", "stu-1",
                student("user-9"), List.of("teacher-1"), true);
    }

    @Test
    void submitNeverLoadsTheFullAudience() {
        when(lms.assignmentSummary("erg", "asg-1")).thenReturn(Optional.of(summary));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(new Submitter("An", "user-9", "class-1", "3/1", "TH X")));

        consumer.on(submitted("submitted", true));

        verify(lms, never()).assignmentAudience(anyString(), anyString());
    }

    @Test
    void everyClassManagerIsToldOnceAlongsideTheAssigningTeacher() {
        when(lms.assignmentSummary("erg", "asg-1")).thenReturn(Optional.of(summary));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(student("user-9")));
        when(lms.classManagers("erg", "class-1")).thenReturn(List.of("homeroom-1", "teacher-1", "subject-2"));

        consumer.on(submitted("submitted", false));

        List<String> managers = List.of("teacher-1", "homeroom-1", "subject-2");
        verify(publisher).attemptSubmitted("attempt-submitted:att-1", "erg", "asg-1", "Bai 1", "att-1", "stu-1",
                student("user-9"), managers, false);
        verify(publisher).supportNeededLowScore("low-score:asg-1:stu-1", "erg", "asg-1", "Bai 1",
                "att-1", "stu-1", "user-9", "An", 3.0, 10.0, managers);
    }

    @Test
    void assignmentWithoutAssigningTeacherStillReachesTheClassManagers() {
        when(lms.assignmentSummary("erg", "asg-1"))
                .thenReturn(Optional.of(new AssignmentSummary("asg-1", "Bai 1", "class-1", null)));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(student("user-9")));
        when(lms.classManagers("erg", "class-1")).thenReturn(List.of("homeroom-1"));

        consumer.on(submitted("submitted", true));

        verify(publisher).attemptSubmitted("attempt-submitted:att-1", "erg", "asg-1", "Bai 1", "att-1", "stu-1",
                student("user-9"), List.of("homeroom-1"), false);
    }

    @Test
    void nobodyInChargeMeansNothingIsSent() {
        when(lms.assignmentSummary("erg", "asg-1"))
                .thenReturn(Optional.of(new AssignmentSummary("asg-1", "Bai 1", "class-1", null)));
        when(lms.submitter("erg", "stu-1", "class-1")).thenReturn(Optional.of(student("user-9")));

        consumer.on(submitted("submitted", false));

        verifyNoInteractions(publisher);
    }

    private static Submitter student(String userId) {
        return new Submitter("An", userId, "class-1", "3/1", "TH X");
    }

    private LmsAttemptSubmitted submitted(String status, boolean passed) {
        return new LmsAttemptSubmitted("attempt-submitted:att-1", "erg", "att-1", "asg-1", "stu-1", status,
                3.0, 10.0, passed, OffsetDateTime.now(), false);
    }
}
