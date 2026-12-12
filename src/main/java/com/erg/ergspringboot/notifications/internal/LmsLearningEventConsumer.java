package com.erg.ergspringboot.notifications.internal;

import com.erg.ergspringboot.lms.LmsAssignmentCreated;
import com.erg.ergspringboot.lms.LmsAttemptSubmitted;
import com.erg.ergspringboot.lms.LmsNotificationProjection;
import com.erg.ergspringboot.lms.LmsNotificationProjection.AssignmentSummary;
import com.erg.ergspringboot.lms.LmsNotificationProjection.Submitter;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.notifications.internal.LmsNotificationEventPublisher;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import com.erg.ergspringboot.platform.security.TenantContext;
import org.springframework.transaction.annotation.Propagation;

/** Notifications-owned consumer that turns LMS learning events into in-app notifications (C10). */
@Component
public class LmsLearningEventConsumer {

    private final LmsNotificationProjection lms;
    private final LmsNotificationEventPublisher notifications;

    public LmsLearningEventConsumer(LmsNotificationProjection lms, LmsNotificationEventPublisher notifications) {
        this.lms = lms;
        this.notifications = notifications;
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(LmsAssignmentCreated event) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(event.tenantId(), null, "system"))) {
            // A deleted assignment has nobody left to notify; completing the event is correct.
            lms.assignmentAudience(event.tenantId(), event.assignmentId()).ifPresent(audience ->
                    notifications.assignmentCreated(event.eventId(), event.tenantId(), audience.assignmentId(),
                            audience.title(), audience.classId(), audience.studentUserIds(), event.actorId()));
        }
    }

    @ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
    public void on(LmsAttemptSubmitted event) {
        if (event.assignmentId() == null) return; // self-practice: no teacher to tell
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(event.tenantId(), null, "system"))) {
            // Submit is the hot path: it must not load the whole recipient list just to find the teacher.
            AssignmentSummary audience = lms.assignmentSummary(event.tenantId(), event.assignmentId()).orElse(null);
            if (audience == null) {
                return;
            }
            Submitter student = lms.submitter(event.tenantId(), event.studentId(), audience.classId())
                    .orElse(new Submitter(event.studentId(), null, audience.classId(), null, null));
            // A teacher runs many classes and schools: everyone in charge of the class hears about it, not only the
            // teacher who assigned it (BUG-083).
            Set<String> recipients = new LinkedHashSet<>();
            if (audience.assignedBy() != null) recipients.add(audience.assignedBy());
            recipients.addAll(lms.classManagers(event.tenantId(), student.classId()));
            if (recipients.isEmpty()) {
                return;
            }
            List<String> teachers = List.copyOf(recipients);
            // created_by references users(id): the student's login account, never the lms_students id.
            String studentUserId = student.userId();
            String studentName = student.fullName();
            // The publisher sends an on-time hand-in only to a teacher who switched that on; a late one always.
            notifications.attemptSubmitted(event.eventId(), event.tenantId(), event.assignmentId(), audience.title(),
                    event.attemptId(), event.studentId(), student, teachers, event.late());
            // A needs_review score is provisional (manual answers count as 0), so it is not a low score yet.
            if (!event.passed() && !LmsStatePolicy.attemptNeedsReview(event.status())) {
                // Keyed per student per assignment, not per attempt: a practice redone five times below the
                // pass mark tells the teacher once (the command service drops a repeated key).
                notifications.supportNeededLowScore("low-score:" + event.assignmentId() + ":" + event.studentId(), event.tenantId(),
                        event.assignmentId(), audience.title(), event.attemptId(), event.studentId(), studentUserId, studentName,
                        event.score(), event.maxScore(), teachers);
            }
        }
    }
}
