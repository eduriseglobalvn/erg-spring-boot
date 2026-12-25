package com.erg.ergspringboot.notifications.internal;

import com.erg.ergspringboot.lms.LmsAssignmentReminderNotifier;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Hands the teacher's "Nhắc em chưa nộp" of the live progress page to the notification outbox. */
@Component
class LmsAssignmentReminderNotifierAdapter implements LmsAssignmentReminderNotifier {

    static final String TYPE = "ASSIGNMENT_REMINDER";

    private final NotificationCommandService commands;
    private final TransactionTemplate isolated;

    LmsAssignmentReminderNotifierAdapter(NotificationCommandService commands, PlatformTransactionManager transactionManager) {
        this.commands = commands;
        // own transaction: a failed notice must never mark the teacher's request rollback-only
        this.isolated = new TransactionTemplate(transactionManager);
        this.isolated.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void remind(String tenantId, String actorUserId, String dedupeKey, String assignmentId, String studentUserId,
                       String title, String body) {
        isolated.executeWithoutResult(status -> commands.enqueue(new NotificationCommand(tenantId, actorUserId, dedupeKey,
                TYPE, "assignment", assignmentId, title, body, "/student", "normal", NotificationCommandService.STUDENT_PORTAL,
                List.of(studentUserId), null, Map.of("assignmentId", assignmentId))));
    }
}
