package com.erg.ergspringboot.timekeeping.internal.punch;

import com.erg.ergspringboot.calendar.TeacherPeriod;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PeriodView;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchCommand;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchResult;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchView;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchWindow;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkShiftRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Records a punch at the server clock; no location and no face are asked for. Order: key, replay of the same key,
 * school/shift, already-punched IN, period lock, punch window (all in one read-only transaction); then the periods
 * are read with no transaction open; then in one write transaction the code is drawn (its counter row lock serialises
 * writers of the tenant-day until commit), the already-punched IN re-checked, the row saved and the day recomputed.
 */
@Service
public class PunchService {

    static final int MAX_KEY_LENGTH = 100;

    private final TkPunchRepository punches;
    private final TkSiteRepository sites;
    private final TkShiftRepository shifts;
    private final WorkContextResolver context;
    private final PunchCodeGenerator codes;
    private final DayAggregationService days;
    private final TeacherPeriodReader calendar;
    private final Clock clock;
    private final TransactionTemplate readOnly;
    private final TransactionTemplate write;

    PunchService(TkPunchRepository punches, TkSiteRepository sites, TkShiftRepository shifts,
            WorkContextResolver context, PunchCodeGenerator codes, DayAggregationService days,
            TeacherPeriodReader calendar, Clock clock, PlatformTransactionManager transactionManager) {
        this.punches = punches;
        this.sites = sites;
        this.shifts = shifts;
        this.context = context;
        this.codes = codes;
        this.days = days;
        this.calendar = calendar;
        this.clock = clock;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.write = new TransactionTemplate(transactionManager);
    }

    /**
     * Three phases so a pooled connection is never held across a second connection: (1) read-only checks in one short
     * transaction, (2) the teacher's periods with no transaction open, (3) one write transaction: counter row, IN
     * re-check, save, day recompute. Coordinates and photo of the command are ignored.
     */
    public PunchResult punch(String tenantId, String userId, String idempotencyKey, PunchCommand cmd) {
        String key = requireKey(idempotencyKey);
        requireValidReading(cmd);
        Checked checked = readOnly.execute(status -> check(tenantId, userId, key, cmd));
        if (checked.done() != null) return result(checked.done().punch(), checked.done().already());

        Optional<List<TeacherPeriod>> periods = calendar.read(tenantId, userId, checked.date(), checked.date());
        Done saved = write.execute(status -> save(tenantId, userId, key, cmd, checked, periods));
        // a new punch is on the shift just checked; an already-punched one is read back with its own
        return result(saved.punch(), saved.already(), saved.already() ? null : checked.shift(), () -> periods);
    }

    private Checked check(String tenantId, String userId, String key, PunchCommand cmd) {
        Optional<TkPunch> replay = punches.findByTenantIdAndUserIdAndIdempotencyKey(tenantId, userId, key);
        if (replay.isPresent()) return Checked.done(replay.get(), false);

        Instant now = clock.instant();
        LocalDate date = LocalDate.ofInstant(now, WorkContextResolver.ZONE);
        String schoolId = context.schoolOf(tenantId, userId, date).orElseThrow(() -> unprocessable("NO_SCHEDULE",
                "Bạn chưa được xếp ca chấm công"));
        TkShift shift = context.shiftFor(tenantId, schoolId, date).orElseThrow(() -> unprocessable("NO_SHIFT",
                "Hôm nay không có ca làm việc"));
        List<TkPunch> today = punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(tenantId, userId, date);
        if (cmd.direction() == PunchDirection.IN) {
            Optional<TkPunch> firstIn = DayAggregationService.firstIn(today);
            if (firstIn.isPresent()) return Checked.done(firstIn.get(), true);
        }
        if (context.isLocked(tenantId, schoolId, date)) throw WorkContextResolver.periodLocked();
        String refused = PunchWindow.of(date, shift, context.policyFor(tenantId, schoolId, date))
                .refusal(cmd.direction(), LocalDateTime.ofInstant(now, WorkContextResolver.ZONE));
        if (refused != null) throw unprocessable("OUTSIDE_PUNCH_WINDOW", refused);
        return new Checked(null, now, date, schoolId, shift,
                context.isRemote(tenantId, schoolId, userId, date, shift.getId()));
    }

    private Done save(String tenantId, String userId, String key, PunchCommand cmd, Checked c,
            Optional<List<TeacherPeriod>> periods) {
        String code = codes.next(tenantId, c.date());
        if (cmd.direction() == PunchDirection.IN) {
            // A concurrent IN with another key may have committed between the first check and the counter lock.
            Optional<TkPunch> firstIn = DayAggregationService.firstIn(
                    punches.findByTenantIdAndUserIdAndWorkDateOrderByServerTimeAscCodeAsc(tenantId, userId, c.date()));
            if (firstIn.isPresent()) return new Done(firstIn.get(), true);
        }
        TkPunch punch = new TkPunch();
        punch.setTenantId(tenantId);
        punch.setSchoolId(c.schoolId());
        punch.setUserId(userId);
        punch.setShiftId(c.shift().getId());
        punch.setWorkDate(c.date());
        punch.setDirection(cmd.direction());
        punch.setServerTime(c.now());
        punch.setStatus(PunchStatus.VALID);
        punch.setRemote(c.remote());
        punch.setMockReported(cmd.mockReported());
        punch.setMethod(c.remote() ? "REMOTE" : "WEB");
        punch.setReason(blankToNull(cmd.reason()));
        punch.setIdempotencyKey(key);
        punch.setCode(code);
        TkPunch saved = punches.saveAndFlush(punch);
        days.recompute(tenantId, userId, c.date(), periods);
        return new Done(saved, false);
    }

    /** Phase-1 outcome: {@code done} is a replay / already-punched answer, otherwise the inputs for phase 3. */
    private record Checked(Done done, Instant now, LocalDate date, String schoolId, TkShift shift, boolean remote) {
        static Checked done(TkPunch punch, boolean already) {
            return new Checked(new Done(punch, already), null, null, null, null, false);
        }
    }

    private record Done(TkPunch punch, boolean already) {}

    /** Read-only replay for the facade after a concurrent insert of the same key lost the unique-constraint race. */
    @Transactional(readOnly = true)
    public Optional<PunchResult> replay(String tenantId, String userId, String idempotencyKey) {
        return punches.findByTenantIdAndUserIdAndIdempotencyKey(tenantId, userId, idempotencyKey)
                .map(p -> result(p, false));
    }

    /** Always built from the stored row, so a replay or an already-punched answer equals the original response. */
    private PunchResult result(TkPunch punch, boolean alreadyPunched) {
        return result(punch, alreadyPunched, null,
                () -> calendar.read(punch.getTenantId(), punch.getUserId(), punch.getWorkDate(), punch.getWorkDate()));
    }

    /** {@code known}: the punch's shift when the caller holds it, else null and it is read. */
    private PunchResult result(TkPunch punch, boolean alreadyPunched, TkShift known,
            Supplier<Optional<List<TeacherPeriod>>> dayPeriods) {
        String siteName = punch.getSiteId() == null ? null
                : sites.findById(punch.getSiteId()).map(TkSite::getName).orElse(null);
        TkShift shift = known != null || punch.getShiftId() == null ? known
                : shifts.findById(punch.getShiftId()).orElse(null);
        Integer minutesVsShift = null;
        PeriodView next = null;
        if (shift != null) {
            LocalDateTime local = LocalDateTime.ofInstant(punch.getServerTime(), WorkContextResolver.ZONE);
            LocalDateTime reference = punch.getWorkDate().atTime(
                    punch.getDirection() == PunchDirection.IN ? shift.getStartTime() : shift.getEndTime());
            minutesVsShift = (int) Duration.between(reference, local).toMinutes();
            next = dayPeriods.get().orElse(List.of()).stream()
                    .filter(p -> p.start().isAfter(punch.getServerTime()))
                    .findFirst()
                    .map(p -> new PeriodView(p.start(), p.end(), p.className(), p.subject(), p.room()))
                    .orElse(null);
        }
        return new PunchResult(punch.getStatus(), view(punch, siteName), alreadyPunched, minutesVsShift, next, null);
    }

    public static PunchView view(TkPunch p, String siteName) {
        return new PunchView(p.getId(), p.getCode(), p.getDirection(), p.getServerTime(), p.getStatus(), siteName,
                p.getDistanceM(), p.getMethod(), Boolean.TRUE.equals(p.getRemote()), p.getReason());
    }

    private static String requireKey(String key) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new TimekeepingException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED",
                    "Thiếu hoặc sai header Idempotency-Key");
        }
        return key;
    }

    private static void requireValidReading(PunchCommand cmd) {
        if (cmd == null || cmd.direction() == null) badReading("Thiếu hướng chấm (vào/ra)");
        if (cmd.lat() != null && !(Double.isFinite(cmd.lat()) && Math.abs(cmd.lat()) <= 90)) badReading("Vĩ độ không hợp lệ");
        if (cmd.lng() != null && !(Double.isFinite(cmd.lng()) && Math.abs(cmd.lng()) <= 180)) badReading("Kinh độ không hợp lệ");
        if (cmd.accuracyM() != null && !(Double.isFinite(cmd.accuracyM()) && cmd.accuracyM() >= 0)) {
            badReading("Độ chính xác GPS không hợp lệ");
        }
        if (cmd.reason() != null && cmd.reason().length() > 500) badReading("Lý do tối đa 500 ký tự");
    }

    private static void badReading(String messageVi) {
        throw new TimekeepingException(HttpStatus.BAD_REQUEST, "INVALID_PUNCH", messageVi);
    }

    private static TimekeepingException unprocessable(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.UNPROCESSABLE_ENTITY, code, messageVi);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
