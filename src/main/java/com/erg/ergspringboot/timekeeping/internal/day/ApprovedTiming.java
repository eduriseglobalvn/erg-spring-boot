package com.erg.ergspringboot.timekeeping.internal.day;

import com.erg.ergspringboot.timekeeping.TimingExcuse;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * The late arrivals and early leaves an approved explanation covers (owner, 02/01/2027: they are no longer counted).
 * Read from the requests, not stored on the day row, so taking a request back or an old approval needs no recompute;
 * the row keeps the real minutes.
 */
public final class ApprovedTiming {

    private record Key(String userId, LocalDate date) {}

    private final Set<Key> late = new HashSet<>();
    private final Set<Key> early = new HashSet<>();

    /** {@code approved}: approved requests of the people and days to judge; any other kind among them is ignored. */
    public ApprovedTiming(Collection<TkRequest> approved) {
        approved.stream().filter(TkRequest::explainsTiming).forEach(r -> {
            Key key = new Key(r.getUserId(), r.getWorkDate());
            if (r.getProposedIn() != null) late.add(key);
            if (r.getProposedOut() != null) early.add(key);
        });
    }

    public boolean lateApproved(TkDay day) {
        return day.getLateMinutes() > 0 && late.contains(key(day));
    }

    public boolean earlyApproved(TkDay day) {
        return day.getEarlyMinutes() > 0 && early.contains(key(day));
    }

    /** The one rule for "đi muộn" on every screen and total. */
    public boolean countsLate(TkDay day) {
        return day.getLateMinutes() > 0 && !lateApproved(day);
    }

    /** Null while a side is still unexplained, or when the day was neither late nor early. */
    public TimingExcuse excuse(TkDay day) {
        boolean lateSide = lateApproved(day);
        boolean earlySide = earlyApproved(day);
        if (countsLate(day) || day.getEarlyMinutes() > 0 && !earlySide) return null;
        if (lateSide && earlySide) return TimingExcuse.BOTH;
        return lateSide ? TimingExcuse.LATE : earlySide ? TimingExcuse.EARLY : null;
    }

    private static Key key(TkDay day) {
        return new Key(day.getUserId(), day.getWorkDate());
    }
}
