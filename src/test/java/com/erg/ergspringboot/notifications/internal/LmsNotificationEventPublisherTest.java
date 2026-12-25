package com.erg.ergspringboot.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.erg.ergspringboot.lms.LmsNotificationProjection.Submitter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LmsNotificationEventPublisherTest {

    private static final String TENANT_ID = "erg";
    private static final String ASSIGNMENT_ID = "assign-1";
    private static final String ASSIGNMENT_TITLE = "Bai tap 1";
    private static final String CLASS_ID = "class-1";
    private static final String ATTEMPT_ID = "attempt-1";
    private static final String STUDENT_ID = "student-1";
    private static final String STUDENT_USER_ID = "user-of-student-1";
    private static final String STUDENT_NAME = "Nguyen Van A";
    private static final Submitter STUDENT = new Submitter(STUDENT_NAME, STUDENT_USER_ID, CLASS_ID, "3/1", "Trường TH X");
    private static final String DUE_AT = "2026-06-20T23:59:59+07:00";
    private static final String CREATED_BY = "teacher-1";

    @Mock
    private NotificationCommandService notificationCommandService;

    @InjectMocks
    private LmsNotificationEventPublisher publisher;

    @Captor
    private ArgumentCaptor<NotificationCommand> commandCaptor;

    @Test
    void assignmentCreated_enqueuesCommandWithCorrectArgs() {
        List<String> studentUserIds = List.of("stu-1", "stu-2");
        publisher.assignmentCreated("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, CLASS_ID, studentUserIds, CREATED_BY);
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.tenantId()).isEqualTo(TENANT_ID);
        assertThat(cmd.eventType()).isEqualTo("ASSIGNMENT_CREATED");
        assertThat(cmd.sourceType()).isEqualTo("assignment");
        assertThat(cmd.sourceId()).isEqualTo(ASSIGNMENT_ID);
        assertThat(cmd.priority()).isEqualTo("normal");
        assertThat(cmd.portal()).as("the inbox the student client reads").isEqualTo("elearning");
        assertThat(cmd.createdBy()).isEqualTo(CREATED_BY);
        assertThat(cmd.idempotencyKey()).isEqualTo("evt-1");
        assertThat(cmd.userIds()).isEqualTo(studentUserIds);
        assertThat(cmd.title()).contains("Bài tập mới");
        assertThat(cmd.data()).containsKeys("assignmentId", "classId");
    }

    @Test
    void assignmentCreated_doesNotEnqueueWhenStudentIdsIsEmpty() {
        publisher.assignmentCreated("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, CLASS_ID, List.of(), CREATED_BY);
        verify(notificationCommandService, never()).enqueue(any());
    }

    @Test
    void assignmentCreated_propagatesFailureSoTheModuleEventIsRedelivered() {
        doThrow(new RuntimeException("simulated failure")).when(notificationCommandService).enqueue(any());
        assertThatThrownBy(() -> publisher.assignmentCreated("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE,
                CLASS_ID, List.of("stu-1"), CREATED_BY)).hasMessage("simulated failure");
    }

    @Test
    void assignmentDueSoon_enqueuesCommandWithCorrectArgs() {
        publisher.assignmentDueSoon(TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, DUE_AT, List.of("stu-1"));
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.eventType()).isEqualTo("ASSIGNMENT_DUE_SOON");
        assertThat(cmd.portal()).isEqualTo("elearning");
        assertThat(cmd.createdBy()).as("no users row named system; FK to users").isNull();
        assertThat(cmd.priority()).isEqualTo("normal");
        assertThat(cmd.title()).contains("Sắp đến hạn");
    }

    @Test
    void assignmentOverdue_enqueuesCommandWithCorrectArgs() {
        publisher.assignmentOverdue(TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, DUE_AT, List.of("stu-1"));
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.eventType()).isEqualTo("ASSIGNMENT_OVERDUE");
        assertThat(cmd.portal()).isEqualTo("elearning");
        assertThat(cmd.createdBy()).isNull();
        assertThat(cmd.priority()).isEqualTo("high");
        assertThat(cmd.title()).contains("Quá hạn");
    }

    @Test
    void onTimeAttemptIsSilentUntilTheTeacherSwitchesItOn() {
        publisher.attemptSubmitted("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, ATTEMPT_ID,
                STUDENT_ID, STUDENT, List.of("teacher-1"), false);
        verify(notificationCommandService, never()).enqueue(any());
    }

    @Test
    void attemptSubmitted_enqueuesCommandWithCorrectArgs() {
        org.mockito.Mockito.when(notificationCommandService.optedIn(TENANT_ID, "lms", "ATTEMPT_SUBMITTED",
                List.of("teacher-1", "teacher-2"))).thenReturn(List.of("teacher-1"));
        publisher.attemptSubmitted("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, ATTEMPT_ID,
                STUDENT_ID, STUDENT, List.of("teacher-1", "teacher-2"), false);
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        assertThat(commandCaptor.getValue().userIds()).containsExactly("teacher-1");
    }

    @Test
    void attemptSubmitted_commandFields() {
        org.mockito.Mockito.when(notificationCommandService.optedIn(TENANT_ID, "lms", "ATTEMPT_SUBMITTED",
                List.of("teacher-1"))).thenReturn(List.of("teacher-1"));
        publisher.attemptSubmitted("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, ATTEMPT_ID,
                STUDENT_ID, STUDENT, List.of("teacher-1"), false);
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.eventType()).isEqualTo("ATTEMPT_SUBMITTED");
        assertThat(cmd.sourceType()).isEqualTo("attempt");
        assertThat(cmd.sourceId()).isEqualTo(ATTEMPT_ID);
        // created_by references users(id): the student's login account, never the lms_students id.
        assertThat(cmd.createdBy()).isEqualTo(STUDENT_USER_ID);
        assertThat(cmd.data().get("studentId")).isEqualTo(STUDENT_ID);
        assertThat(cmd.title()).contains("đã được nộp");
    }

    @Test
    void lateAttemptIsRoutedToItsOwnEventType() {
        publisher.attemptSubmitted("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, ATTEMPT_ID,
                STUDENT_ID, STUDENT, List.of("teacher-1"), true);
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.eventType()).isEqualTo("ATTEMPT_SUBMITTED_LATE");
        assertThat(cmd.portal()).as("teachers keep the lms inbox").isEqualTo("lms");
        assertThat(cmd.idempotencyKey()).isEqualTo("evt-1");
        assertThat(cmd.title()).contains("trễ hạn");
    }

    @Test
    void attemptSubmitted_namesTheClassAndSchoolOfTheStudent() {
        publisher.attemptSubmitted("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, ATTEMPT_ID,
                STUDENT_ID, STUDENT, List.of("teacher-1"), true);
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.bodyPreview())
                .isEqualTo("Học sinh Nguyen Van A (lớp 3/1 – Trường TH X) đã nộp trễ hạn bài \"Bai tap 1\".");
        assertThat(cmd.data()).containsEntry("classId", CLASS_ID).containsEntry("className", "3/1")
                .containsEntry("schoolName", "Trường TH X");
    }

    @Test
    void classLabel_leavesOutWhatIsUnknown() {
        assertThat(LmsNotificationEventPublisher.classLabel(new Submitter("A", null, null, "Lớp 3/1", null)))
                .isEqualTo(" (Lớp 3/1)");
        assertThat(LmsNotificationEventPublisher.classLabel(new Submitter("A", null, null, null, "TH X")))
                .isEqualTo(" (TH X)");
        assertThat(LmsNotificationEventPublisher.classLabel(new Submitter("A", null, null, " ", null))).isEmpty();
    }

    @Test
    void deadlinePassed_targetsTheAssigningTeacherOnceWithTheMissingCount() {
        publisher.assignmentDeadlinePassed(TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, CLASS_ID, CREATED_BY, 3, 30);
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.eventType()).isEqualTo("ASSIGNMENT_DEADLINE_PASSED");
        assertThat(cmd.userIds()).containsExactly(CREATED_BY);
        assertThat(cmd.idempotencyKey()).isEqualTo("assignment-deadline:" + ASSIGNMENT_ID);
        assertThat(cmd.createdBy()).isNull();
        assertThat(cmd.bodyPreview()).contains("3/30");
    }

    @Test
    void supportNeededLowScore_enqueuesCommandWithCorrectArgs() {
        publisher.supportNeededLowScore("evt-1", TENANT_ID, ASSIGNMENT_ID, ASSIGNMENT_TITLE, ATTEMPT_ID,
                STUDENT_ID, STUDENT, 30.0, 100.0, List.of("teacher-1"));
        verify(notificationCommandService).enqueue(commandCaptor.capture());
        NotificationCommand cmd = commandCaptor.getValue();
        assertThat(cmd.eventType()).isEqualTo("SUPPORT_NEEDED_LOW_SCORE");
        assertThat(cmd.priority()).isEqualTo("high");
        assertThat(cmd.createdBy()).isEqualTo(STUDENT_USER_ID);
        assertThat(cmd.data().get("score")).isEqualTo("30.0");
        // a teacher runs many classes and schools: the notice names both
        assertThat(cmd.title()).isEqualTo("Cần hỗ trợ: Nguyen Van A (lớp 3/1 – Trường TH X) - " + ASSIGNMENT_TITLE);
        assertThat(cmd.bodyPreview()).startsWith("Học sinh Nguyen Van A (lớp 3/1 – Trường TH X) đạt điểm thấp");
        assertThat(cmd.data()).containsEntry("className", "3/1").containsEntry("schoolName", "Trường TH X");
    }
}
