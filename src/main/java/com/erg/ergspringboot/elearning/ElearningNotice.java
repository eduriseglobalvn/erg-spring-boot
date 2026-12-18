package com.erg.ergspringboot.elearning;

import java.util.List;

/**
 * Published inside the writing transaction (listeners run after commit, at-least-once): somebody should hear about a
 * discussion reply, an inbox message or a support ticket. {@code eventId} doubles as the notification idempotency key;
 * {@code portal} is the inbox it lands in ("elearning" student, "lms" teacher, "lcms" admin); {@code actionUrl} may be null.
 */
public record ElearningNotice(
        String eventId,
        String tenantId,
        String eventType,
        String sourceType,
        String sourceId,
        String title,
        String preview,
        String actorId,
        List<String> recipientUserIds,
        String portal,
        String actionUrl
) {
}
