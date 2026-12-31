package com.erg.ergspringboot.timekeeping.internal.schedule;

import com.erg.ergspringboot.notifications.NotificationPushOptions;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.SaturdayMode;
import com.erg.ergspringboot.timekeeping.persistence.TkHolidayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** When a missing punch is reminded: one rule for the push job and the in-app popup, so they never disagree. */
@Component
public class PunchReminders {

    /** {@code at}: the moment the reminder became due. */
    public record Due(PunchDirection direction, LocalDateTime at) {}

    /** After this long a reminder is stale: no longer sent, and dropped by the push service. */
    public static final Duration LIFETIME = Duration.ofHours(2);
    private static final int BEFORE_CLOSE_MIN = 30;

    private final TkHolidayRepository holidays;
    private final SaturdayModeResolver saturdays;

    PunchReminders(TkHolidayRepository holidays, SaturdayModeResolver saturdays) {
        this.holidays = holidays;
        this.saturdays = saturdays;
    }

    /**
     * The reminder due at {@code now}: IN until the shift ends, OUT (only after an IN) until OUT closes. Empty before
     * its time and once punched. A time at or after the close moves to 30 minutes before it, so a school whose shift
     * closes early is still reminded, but never before the shift starts (IN) or ends (OUT).
     */
    public static Optional<Due> due(TkShift shift, TkPolicy policy, boolean in, boolean out, LocalDateTime now) {
        if (out) return Optional.empty();
        LocalDate date = now.toLocalDate();
        PunchWindow window = PunchWindow.of(date, shift, policy);
        LocalDateTime closes = in ? window.outCloses() : window.inCloses();
        LocalDateTime from = date.atTime(in ? shift.getEndTime() : shift.getStartTime());
        LocalDateTime at = from.plusMinutes(in ? policy.getOutRemindAfterEndMin() : policy.getInRemindAfterStartMin());
        if (!at.isBefore(closes)) {
            LocalDateTime beforeClose = closes.minusMinutes(BEFORE_CLOSE_MIN);
            at = beforeClose.isBefore(from) ? from : beforeClose;
        }
        if (now.isBefore(at) || now.isAfter(closes)) return Optional.empty();
        return Optional.of(new Due(in ? PunchDirection.OUT : PunchDirection.IN, at));
    }

    /** How every missing-punch reminder is pushed: woken at once, opens the app, dropped after {@code expiresAt}. */
    public static Map<String, String> push(Instant expiresAt) {
        return Map.of(NotificationPushOptions.URGENCY, NotificationPushOptions.URGENCY_HIGH,
                NotificationPushOptions.OPEN, NotificationPushOptions.OPEN_ACTION,
                NotificationPushOptions.EXPIRES_AT, expiresAt.toString());
    }

    /** An approved request that frees its day from punching: leave or a business trip, not an explanation. */
    public static boolean excuses(TkRequest approved) {
        return approved.getType() != RequestType.EXPLANATION;
    }

    /** A holiday of everyone or of this school. */
    public boolean holiday(String tenantId, String schoolId, LocalDate date) {
        return !holidays.findForSchool(tenantId, schoolId, date, date).isEmpty();
    }

    /** A holiday of everyone or of this school, or a Saturday set as off (WFH Saturdays are still punched). */
    public boolean dayOff(String tenantId, String schoolId, LocalDate date, TkShift shift) {
        return holiday(tenantId, schoolId, date)
                || SaturdayModeResolver.appliesTo(shift, null)
                && saturdays.modeOn(tenantId, date).filter(mode -> mode != SaturdayMode.WFH).isPresent();
    }
}
