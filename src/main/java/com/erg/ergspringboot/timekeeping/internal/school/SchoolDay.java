package com.erg.ergspringboot.timekeeping.internal.school;

import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

/**
 * One person at one school on one day: {@code start} of the first assigned period to {@code end} of the last one. Every
 * window and reminder of the school punch is derived here, so the button, the tracking and the job cannot disagree.
 */
record SchoolDay(TkSchoolAssignment assignment, LocalDate date, Instant start, Instant end, boolean onLeave) {

    static final Duration MARGIN = Duration.ofMinutes(30);
    /** An IN reminder older than this is stale (as the daily rule's). */
    private static final Duration IN_REMINDER_LIFETIME = Duration.ofHours(2);

    Instant opens(PunchDirection direction) {
        return direction == PunchDirection.IN ? start.minus(MARGIN) : end;
    }

    Instant closes(PunchDirection direction) {
        return direction == PunchDirection.IN ? end : end.plus(MARGIN);
    }

    boolean open(PunchDirection direction, Instant now) {
        return !now.isBefore(opens(direction)) && !now.isAfter(closes(direction));
    }

    /** Whether that punch is asked for now: the assignment covers it and the person is not on leave. */
    boolean requires(PunchDirection direction) {
        return !onLeave && covers(direction);
    }

    /** The window of that side closes after the assignment was made and before any stop. */
    boolean covers(PunchDirection direction) {
        Instant closes = closes(direction);
        return closes.isAfter(assignment.getCreatedAt().toInstant())
                && (assignment.getStoppedAt() == null || closes.isBefore(assignment.getStoppedAt().toInstant()));
    }

    /** Whole minutes after the first period started. */
    int lateMinutes(Instant now) {
        return (int) Math.max(0, Duration.between(start, now).toMinutes());
    }

    /** The reminder due now: IN while nothing is punched, OUT only for someone who punched IN. */
    Optional<PunchDirection> due(boolean in, boolean out, Instant now) {
        if (out) return Optional.empty();
        PunchDirection direction = in ? PunchDirection.OUT : PunchDirection.IN;
        boolean due = requires(direction) && !now.isBefore(opens(direction))
                && (in ? !now.isAfter(expiry(direction)) : now.isBefore(expiry(direction)));
        return due ? Optional.of(direction) : Optional.empty();
    }

    /** When the reminder of that side is no longer worth delivering. */
    Instant expiry(PunchDirection direction) {
        if (direction == PunchDirection.OUT) return closes(direction);
        Instant stale = opens(direction).plus(IN_REMINDER_LIFETIME);
        return stale.isBefore(end) ? stale : end;
    }
}
