package com.erg.ergspringboot.timekeeping;

import com.erg.ergspringboot.timekeeping.TimekeepingViews.SiteView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Request/response shapes of the extra punch at the school (erg-system#584 part 2). Times are server times. */
public final class SchoolPunchViews {

    private SchoolPunchViews() {}

    public enum SchoolAssignmentStatus { ACTIVE, UPCOMING, ENDED, STOPPED }

    public enum SchoolInState { NOT_OPEN, PENDING, ON_TIME, LATE, MISSING }

    public enum SchoolOutState { NOT_OPEN, PENDING, DONE, MISSING }

    /** {@code slotId} is opaque to clients. {@code missing}: no published period matches it in the next 28 days. */
    public record SchoolSlot(String slotId, int weekday, String start, String end, String className, String subjectName,
            boolean missing) {}

    public record SchoolAssignment(String id, String userId, String userName, String schoolId, LocalDate from,
            LocalDate to, SchoolAssignmentStatus status, List<SchoolSlot> slots) {}

    public record SchoolAssignmentCommand(String userId, String schoolId, List<String> slotIds, LocalDate from,
            LocalDate to) {}

    public record SchoolCandidate(String userId, String userName) {}

    public record SchoolPeriodOptions(boolean hasSite, List<SchoolSlot> slots) {}

    /** {@code inState}/{@code outState} are null when that punch is not required ({@code onLeave}, a stop). */
    public record SchoolPunchRow(LocalDate date, String userId, String name, String schoolId, String schoolName,
            Instant periodStart, Instant periodEnd, Instant inAt, Instant outAt, int lateMinutes,
            SchoolInState inState, SchoolOutState outState, boolean onLeave) {}

    public record SchoolPunchRows(List<SchoolPunchRow> rows) {}

    public record SchoolPunchMark(Instant serverTime, int lateMinutes) {}

    public record SchoolPunchOutMark(Instant serverTime) {}

    /**
     * One school the caller punches at today. {@code blockCode}: NOT_OPEN_YET, WINDOW_CLOSED, PERIOD_LOCKED,
     * ALREADY_OUT or NO_SITE; the button shows when {@code nextDirection} is set and {@code blockCode} is null.
     * {@code reminder} is separate from the day's {@code TodayView.reminder}.
     */
    public record SchoolPunchToday(String schoolId, String schoolName, List<SiteView> sites, Instant periodStart,
            Instant periodEnd, Instant inOpensAt, Instant inClosesAt, Instant outOpensAt, Instant outClosesAt,
            SchoolPunchMark in, SchoolPunchOutMark out, PunchDirection nextDirection, String blockCode,
            String blockReason, int lateMinutesIfNow, PunchDirection reminder) {}

    public record SchoolPunchCommand(String schoolId, PunchDirection direction, Double lat, Double lng,
            Double accuracyM, boolean mockReported) {}

    public record SchoolPunchResult(PunchDirection direction, Instant serverTime, int lateMinutes, String siteName,
            Integer distanceM, boolean alreadyPunched, String messageVi) {}
}
