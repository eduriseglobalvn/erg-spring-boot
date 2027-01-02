package com.erg.ergspringboot.timekeeping;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Request/response shapes of the "my timekeeping" API (`/api/v1/timekeeping/me`). Times are server times. */
public final class TimekeepingViews {

    private TimekeepingViews() {}

    public record ClockView(Instant serverTime) {}

    /** What the device reported; there is deliberately no time field, the server clock decides. */
    public record PunchCommand(
            PunchDirection direction, Double lat, Double lng, Double accuracyM, boolean mockReported, String reason,
            byte[] photo) {}

    /**
     * A tap that never became a punch, reported once the device is online again. {@code tappedAt} is the device's time and
     * only evidence: it never counts as a punch.
     */
    public record PunchAttemptCommand(PunchDirection direction, Instant tappedAt, String reason) {}

    public record SiteView(String id, String name, double lat, double lng, int radiusM) {}

    public record ShiftView(String id, String name, LocalTime start, LocalTime end, BigDecimal workUnits) {}

    /** {@code schoolName}, {@code levelName}: only in today and the day detail, null elsewhere. */
    public record PeriodView(
            Instant start, Instant end, String className, String subject, String room, String schoolName, String levelName) {

        public PeriodView(Instant start, Instant end, String className, String subject, String room) {
            this(start, end, className, subject, room, null, null);
        }
    }

    /** {@code method}: WEB or REMOTE; older punches GPS, GPS_FACE or REMOTE_FACE. */
    public record PunchView(
            String id, String code, PunchDirection direction, Instant serverTime, PunchStatus status, String siteName,
            Integer distanceM, String method, boolean remote, String reason) {}

    /**
     * {@code nextDirection}: null once OUT is done or there is no shift. {@code blockCode}: NO_SHIFT, NOT_OPEN_YET,
     * WINDOW_CLOSED, PERIOD_LOCKED or ALREADY_OUT, with {@code blockReason} to show; both null when punching is open.
     * {@code inOpensAt} / {@code outClosesAt}: "HH:mm", the end of the day being "24:00". {@code reminder}: the punch
     * that is overdue and should be reminded now, else null.
     * {@code schoolPunches}: the schools the caller punches at today, empty for everyone without an assignment.
     */
    public record TodayView(
            LocalDate date,
            Instant serverTime,
            ShiftView shift,
            List<SiteView> sites,
            boolean requireFace,
            boolean allowOutside,
            boolean faceConsented,
            boolean remote,
            int maxAccuracyM,
            PunchView in,
            PunchView out,
            List<PeriodView> periods,
            LocalTime expectedOut,
            boolean periodLocked,
            PunchDirection nextDirection,
            String blockCode,
            String blockReason,
            String inOpensAt,
            String outClosesAt,
            boolean locationRequired,
            PunchDirection reminder,
            List<SchoolPunchViews.SchoolPunchToday> schoolPunches) {}

    /**
     * {@code alreadyPunched}: an IN for this shift already existed and is returned unchanged.
     * {@code minutesVsShift}: positive = late (IN) / after the shift end (OUT), negative = early.
     */
    public record PunchResult(
            PunchStatus verdict, PunchView punch, boolean alreadyPunched, Integer minutesVsShift,
            PeriodView nextPeriod, String messageVi) {}

    /**
     * {@code flags}: REMOTE, FLAGGED, PENDING_REVIEW. {@code leaveKind}: null unless the day is a leave day.
     * {@code inTime} / {@code outTime}: the first real IN and the last real OUT, null without that punch even when an
     * approved explanation stands in for it. {@code periodCount}: lessons taught that day.
     * {@code excuse}: null unless an approved explanation covers all its late / early time.
     */
    public record MonthDayView(
            LocalDate date, DayStatus status, BigDecimal units, List<String> flags, LeaveKind leaveKind, Instant inTime,
            Instant outTime, int periodCount, TimingExcuse excuse) {}

    /** {@code lateCount}, {@code lateMinutes}: without the days whose late arrival has an approved explanation. */
    public record MonthView(
            String period,
            BigDecimal actualUnits,
            BigDecimal standardUnits,
            int lateCount,
            int lateMinutes,
            BigDecimal annualLeaveRemaining,
            long pendingRequests,
            int periods,
            List<MonthDayView> days,
            LocalDate reviewUntil,
            boolean locked) {}

    /** {@code photoUrl} is a 5-minute signed URL; {@code photoPurged} once the 60-day retention removed it. */
    public record DayPunchView(PunchView punch, String photoUrl, boolean photoPurged) {}

    /** {@code lateApproved} / {@code earlyApproved}: an approved explanation covers that side; the minutes stay the real ones. */
    public record DayDetailView(
            LocalDate date,
            DayStatus status,
            ShiftView shift,
            DayPunchView in,
            DayPunchView out,
            List<DayPunchView> punches,
            Missing missing,
            String missingReason,
            List<PeriodView> periods,
            BigDecimal units,
            int lateMinutes,
            int earlyMinutes,
            boolean remote,
            LocalTime suggestedOut,
            int explanationsRemaining,
            List<String> flags,
            LeaveKind leaveKind,
            boolean lateApproved,
            boolean earlyApproved) {}

    /** Bytes of a locally stored punch photo, for the dev-only signed file endpoint. */
    public record PhotoFile(byte[] bytes, String contentType) {}
}
