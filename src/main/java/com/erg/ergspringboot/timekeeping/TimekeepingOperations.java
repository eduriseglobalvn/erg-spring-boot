package com.erg.ergspringboot.timekeeping;

import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ApprovalDetail;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ApprovalPage;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.BulkApproveResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayCorrectionCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.DayRecord;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayImportCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayImportPreview;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.HolidayImportResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SaturdayModeView;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PeriodLockView;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PolicyVersions;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReviewCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RecentPunch;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemoteRuleCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemoteRuleConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ShiftConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteConfig;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Timesheet;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayDashboard;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.ExplanationContext;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.FormFile;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.LeavePreview;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.RequestCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.RequestPage;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.RequestView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.ClockView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.DayDetailView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.MonthView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PhotoFile;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchAttemptCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchResult;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.TodayView;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.admin.ApprovalInboxService;
import com.erg.ergspringboot.timekeeping.internal.admin.CompanySettingsService;
import com.erg.ergspringboot.timekeeping.internal.admin.DayCorrectionService;
import com.erg.ergspringboot.timekeeping.internal.admin.HolidayImportService;
import com.erg.ergspringboot.timekeeping.internal.admin.HolidayService;
import com.erg.ergspringboot.timekeeping.internal.admin.SaturdayModeService;
import com.erg.ergspringboot.timekeeping.internal.admin.PeriodLockService;
import com.erg.ergspringboot.timekeeping.internal.admin.PunchReviewService;
import com.erg.ergspringboot.timekeeping.internal.admin.SiteConfigService;
import com.erg.ergspringboot.timekeeping.internal.admin.SiteShiftConfigService;
import com.erg.ergspringboot.timekeeping.internal.admin.TimekeepingConfigService;
import com.erg.ergspringboot.timekeeping.internal.admin.TimesheetService;
import com.erg.ergspringboot.timekeeping.internal.admin.TodayDashboardService;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.evidence.FaceConsentService;
import com.erg.ergspringboot.platform.storage.LocalPrivateObjectStorage;
import com.erg.ergspringboot.timekeeping.internal.me.SelfViewService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchAttemptService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchService;
import com.erg.ergspringboot.timekeeping.internal.request.ApprovalService;
import com.erg.ergspringboot.timekeeping.internal.request.RequestService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.time.format.DateTimeParseException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Public facade for timekeeping use cases; the only type controllers and other modules call. No JPA type is exposed.
 * The caller's principal must come from the security context, never from request input.
 */
@Service
public class TimekeepingOperations {

    private final PunchService punches;
    private final PunchAttemptService attempts;
    private final SelfViewService views;
    private final DayAggregationService days;
    private final FaceConsentService consents;
    private final ObjectProvider<LocalPrivateObjectStorage> localPhotos;
    private final RequestService requests;
    private final ApprovalService approvals;
    private final Clock clock;
    private final Admin admin;
    private final DayOffs dayOffs;

    /** The admin (A01–A05) use cases, grouped so the facade constructor stays readable. */
    record Admin(TodayDashboardService today, TimesheetService timesheet, PeriodLockService locks,
            PunchReviewService reviews, SiteShiftConfigService sitesShifts, SiteConfigService siteConfigs,
            TimekeepingConfigService config,
            CompanySettingsService company, ApprovalInboxService inbox, DayCorrectionService corrections) {}

    /** Days off and Saturday modes (B11). */
    record DayOffs(HolidayService holidays, HolidayImportService imports, SaturdayModeService saturdays) {}

    TimekeepingOperations(PunchService punches, SelfViewService views, DayAggregationService days,
            FaceConsentService consents, ObjectProvider<LocalPrivateObjectStorage> localPhotos, RequestService requests,
            ApprovalService approvals, Clock clock, TodayDashboardService today, TimesheetService timesheet,
            PeriodLockService locks, PunchReviewService reviews, SiteShiftConfigService sitesShifts,
            SiteConfigService siteConfigs,
            TimekeepingConfigService config, ApprovalInboxService inbox, HolidayService holidays,
            HolidayImportService imports, SaturdayModeService saturdays, CompanySettingsService company,
            DayCorrectionService corrections, PunchAttemptService attempts) {
        this.attempts = attempts;
        this.admin = new Admin(today, timesheet, locks, reviews, sitesShifts, siteConfigs, config, company, inbox, corrections);
        this.dayOffs = new DayOffs(holidays, imports, saturdays);
        this.punches = punches;
        this.views = views;
        this.days = days;
        this.consents = consents;
        this.localPhotos = localPhotos;
        this.requests = requests;
        this.approvals = approvals;
        this.clock = clock;
    }

    public ClockView clock() {
        return new ClockView(clock.instant());
    }

    public TodayView today(ErgPrincipal principal) {
        return views.today(principal.tenantId(), principal.userId());
    }

    /**
     * Same key twice gives the same punch. Two requests with one key racing past the replay check: the loser hits
     * the unique constraint, its transaction (and uploaded photo) rolls back, and it returns the winner's punch.
     */
    public PunchResult punch(ErgPrincipal principal, String idempotencyKey, PunchCommand command) {
        try {
            return punches.punch(principal.tenantId(), principal.userId(), idempotencyKey, command);
        } catch (DataIntegrityViolationException race) {
            return punches.replay(principal.tenantId(), principal.userId(), idempotencyKey).orElseThrow(() -> race);
        }
    }

    /** Keeps a tap that never became a punch as evidence; a key the server already knows is ignored. */
    public void recordPunchAttempt(ErgPrincipal principal, String idempotencyKey, PunchAttemptCommand command) {
        try {
            attempts.record(principal.tenantId(), principal.userId(), idempotencyKey, command);
        } catch (DataIntegrityViolationException sentTwice) {
            // the other request with this key stored it
        }
    }

    public void recordFaceConsent(ErgPrincipal principal) {
        consents.recordConsent(principal.tenantId(), principal.userId());
    }

    public MonthView month(ErgPrincipal principal, String period) {
        try {
            return views.month(principal.tenantId(), principal.userId(), YearMonth.parse(period));
        } catch (DateTimeParseException | NullPointerException invalid) {
            throw new TimekeepingException(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "Kỳ phải có dạng yyyy-MM");
        }
    }

    public DayDetailView day(ErgPrincipal principal, LocalDate date) {
        return views.day(principal, date);
    }

    /** Rebuilds one person's day from its punches (and, from T5, its approved requests). */
    public void recomputeDay(String tenantId, String userId, LocalDate date) {
        days.recompute(tenantId, userId, date);
    }

    public RequestView createRequest(ErgPrincipal principal, RequestCommand command) {
        return requests.create(principal.tenantId(), principal.userId(), command);
    }

    public RequestView updateRequest(ErgPrincipal principal, String id, RequestCommand command) {
        return requests.update(principal.tenantId(), principal.userId(), id, command);
    }

    public RequestView attachRequestForm(ErgPrincipal principal, String id, String fileName, byte[] bytes) {
        return requests.attachForm(principal.tenantId(), principal.userId(), id, fileName, bytes);
    }

    public FormFile requestForm(ErgPrincipal principal, String id) {
        return requests.form(principal.tenantId(), principal.userId(), id);
    }

    /** {@code replacesId}: the caller's pending request this draft takes the place of, or null. */
    public RequestView submitRequest(ErgPrincipal principal, String id, String replacesId) {
        return requests.submit(principal.tenantId(), principal.userId(), id, replacesId);
    }

    public RequestView cancelRequest(ErgPrincipal principal, String id) {
        return requests.cancel(principal.tenantId(), principal.userId(), id);
    }

    public RequestView remindRequest(ErgPrincipal principal, String id) {
        return requests.remind(principal.tenantId(), principal.userId(), id);
    }

    public RequestView request(ErgPrincipal principal, String id) {
        return requests.get(principal.tenantId(), principal.userId(), id);
    }

    public RequestPage myRequests(ErgPrincipal principal, RequestStatus status, int page, int size) {
        return requests.mine(principal.tenantId(), principal.userId(), status, page, size);
    }

    public LeavePreview previewLeave(ErgPrincipal principal, LocalDate from, LocalDate to, DayPart part, LeaveKind kind) {
        return requests.previewLeave(principal.tenantId(), principal.userId(), from, to, part, kind);
    }

    public ExplanationContext explanationContext(ErgPrincipal principal, LocalDate date) {
        return requests.explanationContext(principal.tenantId(), principal.userId(), date);
    }

    /** For the approval inbox (T6): {@code actor} is the verified caller; see ApprovalService for the rules. */
    public void approveStep(String tenantId, String requestId, ErgPrincipal actor, boolean onBehalf, String comment) {
        approvals.approveStep(tenantId, requestId, actor, onBehalf, comment);
    }

    public void rejectStep(String tenantId, String requestId, ErgPrincipal actor, boolean onBehalf, String comment) {
        approvals.rejectStep(tenantId, requestId, actor, onBehalf, comment);
    }

    // ---- admin (timekeeping.manage); tenant and actor always from the verified principal

    public TodayDashboard adminToday(ErgPrincipal p, String schoolId, LocalDate date) {
        return admin.today().today(p.tenantId(), SchoolScope.of(p), schoolId, date);
    }

    public RemindResult remind(ErgPrincipal p, List<String> userIds, String idempotencyKey) {
        return admin.today().remind(p.tenantId(), SchoolScope.of(p), p.userId(), userIds, idempotencyKey);
    }

    public TimekeepingAdminViews.TimesheetAll timesheetAll(ErgPrincipal p, String period, String team, String q) {
        return admin.timesheet().all(p.tenantId(), SchoolScope.of(p), period, team, q);
    }

    public Timesheet timesheet(ErgPrincipal p, String schoolId, String period, String team, String q, int page,
            int size) {
        return admin.timesheet().timesheet(p.tenantId(), SchoolScope.of(p), schoolId, period, team, q, page,
                size);
    }

    public PeriodLockView lockPeriod(ErgPrincipal p, String schoolId, String period, boolean force) {
        return admin.locks().lock(p.tenantId(), SchoolScope.of(p).requireWide(), p.userId(), schoolId, period, force);
    }

    public PeriodLockView reopenPeriod(ErgPrincipal p, String schoolId, String period, String reason) {
        return admin.locks().reopen(p.tenantId(), SchoolScope.of(p).requireWide(), p.userId(), schoolId, period, reason);
    }

    public RecentPunch reviewPunch(ErgPrincipal p, String punchId, PunchReviewCommand command) {
        return admin.reviews().review(p.tenantId(), SchoolScope.of(p), p.userId(), punchId, command);
    }

    public DayRecord dayRecord(ErgPrincipal p, String userId, LocalDate date) {
        return admin.corrections().day(p.tenantId(), SchoolScope.of(p), userId, date);
    }

    public DayRecord correctDay(ErgPrincipal p, String userId, LocalDate date, DayCorrectionCommand command) {
        return admin.corrections().correct(p.tenantId(), SchoolScope.of(p), p.userId(), userId, date, command);
    }

    public List<SiteConfig> sites(ErgPrincipal p, String schoolId) {
        return admin.siteConfigs().sites(p.tenantId(), SchoolScope.of(p), schoolId);
    }

    /** {@code id} null = create. */
    public SiteConfig saveSite(ErgPrincipal p, String id, SiteCommand command) {
        return admin.siteConfigs().saveSite(p.tenantId(), SchoolScope.of(p), p.userId(), id, command);
    }

    public void deleteSite(ErgPrincipal p, String id) {
        admin.siteConfigs().deleteSite(p.tenantId(), SchoolScope.of(p), p.userId(), id);
    }

    public List<ShiftConfig> shifts(ErgPrincipal p, String schoolId) {
        return admin.sitesShifts().shifts(p.tenantId(), SchoolScope.of(p), schoolId);
    }

    public ShiftConfig saveShift(ErgPrincipal p, String id, ShiftCommand command) {
        return admin.sitesShifts().saveShift(p.tenantId(), SchoolScope.of(p), p.userId(), id, command);
    }

    public void deleteShift(ErgPrincipal p, String id) {
        admin.sitesShifts().deleteShift(p.tenantId(), SchoolScope.of(p), p.userId(), id);
    }

    public TimekeepingAdminViews.CompanySettings companySettings(ErgPrincipal p) {
        return admin.company().companySettings(p.tenantId(), SchoolScope.of(p));
    }

    public TimekeepingAdminViews.CompanySettings saveCompanySettings(ErgPrincipal p,
            TimekeepingAdminViews.CompanySettingsCommand command) {
        return admin.company().saveCompanySettings(p.tenantId(), SchoolScope.of(p), p.userId(), command);
    }

    public PolicyVersions policy(ErgPrincipal p, String schoolId) {
        return admin.config().policy(p.tenantId(), SchoolScope.of(p), schoolId);
    }

    public PolicyConfig savePolicy(ErgPrincipal p, String schoolId, PolicyCommand command) {
        return admin.config().savePolicy(p.tenantId(), SchoolScope.of(p), p.userId(), schoolId, command);
    }

    public List<HolidayConfig> holidays(ErgPrincipal p, String schoolId, Integer year) {
        return dayOffs.holidays().holidays(p.tenantId(), SchoolScope.of(p), schoolId, year);
    }

    public List<HolidayConfig> createHoliday(ErgPrincipal p, HolidayCommand command) {
        return dayOffs.holidays().createHoliday(p.tenantId(), p.userId(), command);
    }

    public HolidayConfig updateHoliday(ErgPrincipal p, String id, HolidayCommand command) {
        return dayOffs.holidays().updateHoliday(p.tenantId(), p.userId(), id, command);
    }

    public void deleteHoliday(ErgPrincipal p, String id) {
        dayOffs.holidays().deleteHoliday(p.tenantId(), p.userId(), id);
    }

    /** @param file the uploaded .ics, or null to read the copy saved for the year */
    public HolidayImportPreview holidayImportPreview(ErgPrincipal p, int year, byte[] file) {
        return dayOffs.imports().preview(p.tenantId(), year, file);
    }

    public HolidayImportResult importHolidays(ErgPrincipal p, HolidayImportCommand command) {
        return dayOffs.imports().importHolidays(p.tenantId(), p.userId(), command);
    }

    public List<SaturdayModeView> saturdayModes(ErgPrincipal p, String month) {
        return dayOffs.saturdays().saturdayModes(p.tenantId(), month);
    }

    public SaturdayModeView setSaturdayMode(ErgPrincipal p, LocalDate date, SaturdayMode mode) {
        return dayOffs.saturdays().setSaturdayMode(p.tenantId(), p.userId(), date, mode);
    }

    public List<RemoteRuleConfig> remoteRules(ErgPrincipal p, String schoolId) {
        return admin.config().remoteRules(p.tenantId(), SchoolScope.of(p), schoolId);
    }

    public RemoteRuleConfig saveRemoteRule(ErgPrincipal p, String id, RemoteRuleCommand command) {
        return admin.config().saveRemoteRule(p.tenantId(), SchoolScope.of(p), p.userId(), id, command);
    }

    public void deleteRemoteRule(ErgPrincipal p, String id) {
        admin.config().deleteRemoteRule(p.tenantId(), SchoolScope.of(p), p.userId(), id);
    }

    // ---- approval inbox (timekeeping.approve)

    public ApprovalPage approvals(ErgPrincipal p, ApprovalBox box, RequestType type, String schoolId, DueFilter due,
            int page, int size) {
        return admin.inbox().list(p, box, type, schoolId, due, page, size);
    }

    public ApprovalDetail approval(ErgPrincipal p, String requestId) {
        return admin.inbox().detail(p, requestId);
    }

    public FormFile approvalForm(ErgPrincipal p, String requestId) {
        return admin.inbox().form(p, requestId);
    }

    public RequestView approve(ErgPrincipal p, String requestId, String comment) {
        return admin.inbox().approve(p, requestId, comment);
    }

    public RequestView revoke(ErgPrincipal p, String requestId, String reason) {
        return admin.inbox().revoke(p, requestId, reason);
    }

    public RequestView reject(ErgPrincipal p, String requestId, String comment) {
        return admin.inbox().reject(p, requestId, comment);
    }

    public BulkApproveResult bulkApprove(ErgPrincipal p, List<String> requestIds) {
        return admin.inbox().bulkApprove(p, requestIds);
    }

    /**
     * Dev-only signed photo file (the local store). 404 when photos live in R2 (its presigned URLs are used
     * directly) or the file is gone; 403 for a bad, tampered or expired signature.
     */
    public PhotoFile signedPhoto(String key, long exp, String sig) {
        LocalPrivateObjectStorage local = localPhotos.getIfAvailable();
        if (local == null) throw new TimekeepingException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy ảnh");
        if (!local.verify(key, exp, sig)) {
            throw new TimekeepingException(HttpStatus.FORBIDDEN, "INVALID_SIGNATURE", "Liên kết ảnh không hợp lệ");
        }
        try {
            return local.read(key).map(p -> new PhotoFile(p.bytes(), p.contentType()))
                    .orElseThrow(() -> new TimekeepingException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy ảnh"));
        } catch (IllegalArgumentException refused) {
            throw new TimekeepingException(HttpStatus.FORBIDDEN, "INVALID_SIGNATURE", "Liên kết ảnh không hợp lệ");
        }
    }
}
