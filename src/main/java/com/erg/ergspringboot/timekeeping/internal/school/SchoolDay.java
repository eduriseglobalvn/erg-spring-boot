package com.erg.ergspringboot.timekeeping.internal.school;

import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

/**
 * One person at one school on one day: {@code start} of the first assigned period to {@code end} of the last one. Every
 * window and reminder of the school punch is derived here, so the button, the tracking and the job cannot disagree.
 */
record SchoolDay(TkSchoolAssignment assignment, LocalDate date, Instant start, Instant end, boolean onLeave,
        Times times) {

    /** The company's three settings in force on the day, in minutes. */
    record Times(int inOpensBefore, int inRemindBefore, int outClosesAfter) {
        static Times of(TkPolicy company) {
            return new Times(company.getSchoolInOpensBeforeMin(), company.getSchoolInRemindBeforeMin(),
                    company.getSchoolOutClosesAfterMin());
        }
    }

    /** How far into the first period the IN reminder is still worth showing; counted from the lesson, not the reminder. */
    private static final Duration IN_REMINDER_AFTER_START = Duration.ofMinutes(90);

    Instant opens(PunchDirection direction) {
        return direction == PunchDirection.IN ? beforeStart(times.inOpensBefore()) : end;
    }

    Instant closes(PunchDirection direction) {
        if (direction == PunchDirection.IN) return end;
        // a punch belongs to the day it is made on, so no window reaches into the next one
        Instant closes = end.plus(Duration.ofMinutes(times.outClosesAfter()));
        Instant last = date.plusDays(1).atStartOfDay(WorkContextResolver.ZONE).toInstant().minusSeconds(1);
        return closes.isAfter(last) ? last : closes;
    }

    /** When the reminder of that side starts. */
    private Instant remindsAt(PunchDirection direction) {
        return direction == PunchDirection.IN ? beforeStart(times.inRemindBefore()) : end;
    }

    private Instant beforeStart(int minutes) {
        Instant at = start.minus(Duration.ofMinutes(minutes));
        Instant midnight = date.atStartOfDay(WorkContextResolver.ZONE).toInstant();
        return at.isBefore(midnight) ? midnight : at;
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
        boolean due = requires(direction) && !now.isBefore(remindsAt(direction))
                && (in ? !now.isAfter(expiry(direction)) : now.isBefore(expiry(direction)));
        return due ? Optional.of(direction) : Optional.empty();
    }

    /** When the reminder of that side is no longer worth delivering. */
    Instant expiry(PunchDirection direction) {
        if (direction == PunchDirection.OUT) return closes(direction);
        Instant stale = start.plus(IN_REMINDER_AFTER_START);
        return stale.isBefore(end) ? stale : end;
    }
}
