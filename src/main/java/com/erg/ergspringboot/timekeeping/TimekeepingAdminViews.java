package com.erg.ergspringboot.timekeeping;

import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.RequestView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PeriodView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** Request/response shapes of `/api/v1/timekeeping/admin` and `/api/v1/timekeeping/approvals`. */
public final class TimekeepingAdminViews {

    private TimekeepingAdminViews() {}

    // ---- A01 today

    /** One 15-minute bucket starting at {@code time} (local Vietnam time): counted IN and OUT punches. */
    public record Bucket(LocalTime time, int in, int out) {}

    /** {@code kind}: NOT_PUNCHED_PERIOD_SOON (target = user), PUNCH_REVIEW (target = punch), REQUEST_OVERDUE. */
    public record ActionItem(String kind, String targetId, String userId, String userName, String label) {}

    public record RecentPunch(
            String id, String code, String userId, String userName, String schoolId, String siteName, Instant time,
            PunchDirection direction, PunchStatus status, boolean remote, boolean hasPhoto) {}

    /** Per school ("cơ sở"). */
    public record SiteCount(String schoolId, String name, int total, int present, int late) {}

    public enum TodayPersonStatus { NOT_PUNCHED, PRESENT, BUSINESS, LEAVE, OFF }

    /** Today's published lessons of someone not punched in: one starts in 30 minutes, another time today, or none. */
    public enum TodayPeriodNote { SOON, TODAY, NONE }

    /** {@code lateApproved}: late, with an approved explanation, so not in the dashboard's late counts. */
    public record TodayPerson(String userId, String name, String schoolId, TodayPersonStatus status,
            Instant firstIn, Instant lastOut, int lateMinutes, boolean canRemind, TodayPeriodNote periodNote,
            boolean lateApproved) {}

    /** One admin press of the day; {@code punchedInAt} is the person's counted IN, if any. */
    public record PunchReminder(String userId, String name, Instant at, String remindedBy, Instant punchedInAt) {}

    public record TodayDashboard(
            LocalDate date, int total, int present, int late, int lateMinutesTotal, int notPunched,
            int notPunchedWithPeriodSoon, int leave, int business, long pendingRequests, long overdueRequests,
            List<Bucket> inBuckets, List<ActionItem> actionItems, List<RecentPunch> recentPunches,
            List<SiteCount> bySite, List<TodayPerson> people, List<PunchReminder> reminders) {}

    public record RemindCommand(List<String> userIds) {}

    public record RemindResult(int sent, int skipped) {}

    // ---- A02 timesheet

    /**
     * {@code code}: X, M, ½, P, Ô, CT, KC, KP, L (holiday) or "" (no shift / no row). {@code excuse}: an M day whose
     * late / early time is all approved; null otherwise.
     */
    public record DayCell(int d, String code, TimingExcuse excuse) {}

    /** {@code late}: days late without an approved explanation. */
    public record TimesheetRow(
            String userId, String name, String employeeCode, String team, List<DayCell> days, BigDecimal work,
            int late, BigDecimal leave, BigDecimal kpKc, int periods, int deductMinutes) {}

    public record TimesheetIssues(long missingDays, long pendingRequests) {}

    public record Timesheet(
            String schoolId, String period, int standardDays, BigDecimal standardUnits, PeriodStage stage, LocalDate reviewUntil,
            TimesheetIssues issues, List<TimesheetRow> rows, int page, int size, long total) {}

    /** One school of the merged sheet: closing stays per school, so each carries its own stage. {@code people}: rows touching it. */
    public record TimesheetSchool(String schoolId, String name, PeriodStage stage, LocalDate reviewUntil,
            int standardDays, BigDecimal standardUnits, int people) {}

    /** A person's month at one school. {@code periods} / {@code assistantPeriods}: the teaching-hours monthly table. */
    public record TimesheetSchoolPart(String schoolId, BigDecimal work, int late, BigDecimal leave, BigDecimal kpKc,
            int periods, int assistantPeriods, int deductMinutes) {}

    public record TimesheetAllRow(String userId, String name, String employeeCode, String team, BigDecimal work,
            int late, BigDecimal leave, BigDecimal kpKc, int periods, int assistantPeriods, int deductMinutes,
            List<TimesheetSchoolPart> schools) {}

    /** Read-only month sheet over every school the caller may read: one row per person, split by school. */
    public record TimesheetAll(String period, List<TimesheetSchool> schools, List<TimesheetAllRow> rows) {}

    /** {@code force}: lock although some people can still explain a missing punch of the month. */
    public record PeriodLockCommand(String schoolId, String reason, Boolean force) {}

    public record PeriodLockView(String schoolId, String period, PeriodStage stage, Instant lockedAt, String lockedBy,
            Instant reopenedAt, String reopenedBy) {}

    public record PunchReviewCommand(ReviewDecision decision, String comment) {}

    // ---- one person's day, to correct it

    /**
     * The real times of the day as Phòng đào tạo established them; a null time keeps what is there. {@code reason} is
     * required, shown to the teacher and kept in the history.
     */
    public record DayCorrectionCommand(LocalTime inTime, LocalTime outTime, String reason) {}

    /** {@code by} and {@code note}: who corrected or refused the punch and why; null for the teacher's own punch. */
    public record DayPunch(String id, PunchDirection direction, Instant time, PunchStatus status, String method,
            String note, String by) {}

    /** A tap that never became a punch: {@code tappedAt} is the device's own time, {@code receivedAt} the server's. */
    public record PunchAttempt(PunchDirection direction, Instant tappedAt, Instant receivedAt, String reason) {}

    /** {@code action}: CORRECT_DAY; {@code detail} holds the times and result before and after, and the reason. */
    public record DayChange(Instant at, String by, String action, Map<String, Object> detail) {}

    /**
     * {@code requests}: the approved requests that shape the day. {@code blockCode} says why it cannot be corrected:
     * PERIOD_LOCKED, NO_SHIFT, APPROVED_REQUEST (take that request back first) or FUTURE_DAY; null when it can.
     */
    public record DayRecord(String userId, String name, String schoolId, LocalDate date, DayStatus status, String code,
            BigDecimal units, int lateMinutes, int earlyMinutes, Missing missing, LocalTime shiftStart, LocalTime shiftEnd,
            Instant in, Instant out, List<DayPunch> punches, List<PunchAttempt> attempts, List<RequestView> requests,
            List<DayChange> changes, String blockCode, boolean lateApproved, boolean earlyApproved) {}

    public record RevokeCommand(String reason) {}

    // ---- A03 approvals

    public record ApprovalItem(RequestView request, String requesterName, String schoolId, boolean overdue) {}

    public record ApprovalPage(List<ApprovalItem> items, int page, int size, long total) {}

    /** "Trong tháng: n lần đi muộn, n giải trình đã duyệt" for the requester's month of the request. */
    public record MonthContext(int lateCount, int approvedExplanations) {}

    public record TeammateLeave(String userId, String name, LocalDate fromDate, LocalDate toDate, RequestStatus status) {}

    /** {@code actingOnBehalf}: the caller is not a current-step approver and would act as manager (audited).
     * {@code workedDates}: days of a leave or business request with a punch; approving replaces that work by the request.
     * {@code canRevoke}: the caller may take this approved request back.
     */
    public record ApprovalDetail(
            ApprovalItem item, List<PeriodView> affectedPeriods, MonthContext context, List<TeammateLeave> teammatesOnLeave,
            boolean canAct, boolean actingOnBehalf, List<LocalDate> workedDates, boolean canRevoke) {}

    public record ApprovalComment(String comment) {}

    public record BulkApproveCommand(List<String> requestIds) {}

    public record Skipped(String id, String reason) {}

    public record BulkApproveResult(List<String> approved, List<Skipped> skipped) {}

    // ---- A04 configuration

    public record SiteCommand(String schoolId, String name, String address, BigDecimal lat, BigDecimal lng,
            Integer radiusM, Boolean active, String revision) {}

    public record SiteConfig(String id, String schoolId, String name, String address, BigDecimal lat, BigDecimal lng,
            int radiusM, boolean active, boolean main, String revision) {}

    public record ShiftCommand(String schoolId, String name, LocalTime startTime, LocalTime endTime,
            BigDecimal workUnits, List<Integer> weekdays, Boolean active) {}

    public record ShiftConfig(String id, String schoolId, String name, LocalTime startTime, LocalTime endTime,
            BigDecimal workUnits, List<Integer> weekdays, boolean active) {}

    /** {@code approvalChains}: {"LEAVE":[{"minDays":0,"steps":["MANAGER","SCHOOL_ROLE:VICE_PRINCIPAL"]}],...}. */
    public record PolicyCommand(Integer lateToleranceMin, Integer lateBlockMin, Boolean requireFace,
            Boolean allowOutside, Integer explanationsPerMonth, Integer explanationWindowDays, Integer annualLeaveDays,
            Integer seniorityStepYears, Integer lockDayOfMonth, Map<String, Object> approvalChains) {}

    /** {@code id} is null for the built-in defaults (nothing configured yet). */
    public record PolicyConfig(String id, String schoolId, LocalDate effectiveFrom, int lateToleranceMin,
            int lateBlockMin, boolean requireFace, boolean allowOutside, int explanationsPerMonth,
            int explanationWindowDays, int annualLeaveDays, int seniorityStepYears, int lockDayOfMonth,
            Map<String, Object> approvalChains) {}

    /** {@code next}: a version scheduled for later, if any (saves now take effect the same day). */
    public record PolicyVersions(PolicyConfig current, PolicyConfig next) {}

    /**
     * The company policy in force. {@code outClosesAtMin}: minutes from midnight, 1440 = 24:00. {@code updatedAt} is
     * sent back as {@code expectedUpdatedAt} on save; null while nothing is stored.
     */
    public record CompanyPolicy(int lateToleranceMin, int lateBlockMin, int explanationsPerMonth,
            int explanationWindowDays, int annualLeaveDays, int seniorityStepYears, int lockDayOfMonth,
            int inOpensBeforeMin, int outClosesAtMin, int inRemindAfterStartMin, int outRemindAfterEndMin,
            int schoolInOpensBeforeMin, int schoolInRemindBeforeMin, int schoolOutClosesAfterMin,
            LocalDate effectiveFrom, OffsetDateTime updatedAt) {}

    /** The company rule: the policy and every company shift, switched-off ones included, replaced ones left out. */
    public record CompanySettings(CompanyPolicy policy, List<ShiftConfig> shifts) {}

    /** A null field keeps its value. */
    public record CompanySettingsCommand(Integer lateToleranceMin, Integer lateBlockMin, Integer explanationsPerMonth,
            Integer explanationWindowDays, Integer annualLeaveDays, Integer seniorityStepYears, Integer lockDayOfMonth,
            Integer inOpensBeforeMin, Integer outClosesAtMin, Integer inRemindAfterStartMin,
            Integer outRemindAfterEndMin, Integer schoolInOpensBeforeMin, Integer schoolInRemindBeforeMin,
            Integer schoolOutClosesAfterMin, OffsetDateTime expectedUpdatedAt) {}

    /**
     * Days off (KE_HOACH_LICH_DAY.md 2.6). {@code to} defaults to {@code from} (one day per row for a range). New days
     * off are always system-wide, so there is no school. {@code payMode} is required; {@code teachingAction} defaults to
     * CANCEL; {@code confirmPast} acknowledges cancelling periods that were already taught.
     */
    public record HolidayCommand(LocalDate from, LocalDate to, String name, HolidayKind kind, HolidayPayMode payMode,
            HolidayTeachingAction teachingAction, Boolean confirmPast) {}

    /**
     * {@code schoolId} is set only on rows from before days off became system-wide. {@code affectedPeriods} /
     * {@code affectedSchools}: published periods on that day plus those this day off already cancelled.
     */
    public record HolidayConfig(String id, String schoolId, LocalDate date, String name, HolidayKind kind,
            HolidayPayMode payMode, HolidayTeachingAction teachingAction, String createdByName, int affectedPeriods,
            int affectedSchools) {}

    /** {@code status}: NEW, EXISTS (already a day off) or VERIFY (check against the official announcement). */
    public record HolidayImportPreviewRow(LocalDate date, String lunarDate, String name, HolidayKind kind, String status) {}

    /** {@code source}: where the rows came from (UPLOAD, SAVED or NONE when no saved file exists for the year). */
    public record HolidayImportPreview(String source, LocalDate savedOn, List<HolidayImportPreviewRow> rows) {}

    public record HolidayImportRow(LocalDate date, String name, HolidayKind kind) {}

    /** The rows the user ticked; every one becomes PAID with its periods cancelled. */
    public record HolidayImportCommand(List<HolidayImportRow> rows, Boolean confirmPast) {}

    public record HolidayImportResult(int imported, int skipped) {}

    public record SaturdayModeCommand(SaturdayMode mode) {}

    /**
     * A Saturday, or a Sunday a company shift runs on ({@code mode} null, {@code working} true). {@code working}: false
     * when no shift covers that Saturday, then the times are null and the mode means nothing.
     */
    public record SaturdayModeView(LocalDate date, SaturdayMode mode, boolean working, LocalTime shiftStart,
            LocalTime shiftEnd) {}

    public record RemoteRuleCommand(String schoolId, RemoteRuleKind kind, List<String> userIds, Integer weekday,
            String shiftId, Boolean active) {}

    public record RemoteRuleConfig(String id, String schoolId, RemoteRuleKind kind, List<String> userIds,
            Integer weekday, String shiftId, boolean active) {}
}
