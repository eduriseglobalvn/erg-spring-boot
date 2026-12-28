package com.erg.ergspringboot.notifications;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Optional keys of a message's {@code data} that change how its push is delivered. Without them a push has
 * normal urgency, lives one day and opens the inbox message; an unreadable value counts as absent.
 */
public final class NotificationPushOptions {

    /** {@code high}: delivered at once even to a dozing phone, without URGENT's stay-on-screen behaviour. */
    public static final String URGENCY = "pushUrgency";
    public static final String URGENCY_HIGH = "high";
    /** ISO-8601 instant after which the push is dropped, wherever it is waiting. */
    public static final String EXPIRES_AT = "pushExpiresAt";
    /** {@code action}: a tap opens the message's own actionUrl (a path of this site). */
    public static final String OPEN = "pushOpen";
    public static final String OPEN_ACTION = "action";

    private static final long DAY_SECONDS = Duration.ofDays(1).toSeconds();

    private NotificationPushOptions() {}

    public static boolean highUrgency(Map<String, String> data) {
        return URGENCY_HIGH.equals(data.get(URGENCY));
    }

    /** Seconds the push may still live, at most a day and 0 once expired; empty when no readable expiry is set. */
    public static OptionalInt secondsLeft(Map<String, String> data) {
        String expiresAt = data.get(EXPIRES_AT);
        if (expiresAt == null) return OptionalInt.empty();
        try {
            // rounded up, so the last second still counts as alive
            long millis = Duration.between(Instant.now(), Instant.parse(expiresAt)).toMillis();
            return OptionalInt.of((int) Math.clamp(Math.ceilDiv(millis, 1000L), 0L, DAY_SECONDS));
        } catch (DateTimeException exception) {
            return OptionalInt.empty();
        }
    }
}
