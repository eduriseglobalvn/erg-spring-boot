package com.erg.ergspringboot.lms;

/** Sends class-log notices. Implemented by notifications (it already depends on lms, not the reverse). */
public interface LessonReportNotifier {

    /** {@code dedupeKey} makes a repeat of the same reminder a no-op in the outbox. */
    void remind(String tenantId, String actorUserId, String dedupeKey, String teacherUserId, String title, String body);

    /** Any other class-log notice; {@code portal} is the inbox it lands in ("lms" teacher, "lcms" admin). */
    void notify(String tenantId, String actorUserId, String dedupeKey, String userId, String title, String body, String page, String portal);
}
