package com.erg.ergspringboot.lms;

/** Sends "come back to your assignment" to one student (in-app + push). Implemented by notifications. */
public interface LmsAssignmentReminderNotifier {

    /** {@code dedupeKey} makes a repeat of the same reminder a no-op in the outbox. */
    void remind(String tenantId, String actorUserId, String dedupeKey, String assignmentId, String studentUserId,
                String title, String body);
}
