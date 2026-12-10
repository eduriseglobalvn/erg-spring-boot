package com.erg.ergspringboot.auth;

import java.time.OffsetDateTime;

/**
 * A staff account signed in from a device it has not used recently (BUG-057). Published inside the login
 * transaction; listeners run after commit, at-least-once. {@code eventId} doubles as the notification key.
 */
public record NewDeviceSignedIn(
        String eventId,
        String tenantId,
        String userId,
        String deviceName,
        String ipAddress,
        OffsetDateTime occurredAt
) {
}
