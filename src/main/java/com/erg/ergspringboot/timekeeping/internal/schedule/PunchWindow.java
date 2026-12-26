package com.erg.ergspringboot.timekeeping.internal.schedule;

import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * When a day's punches are accepted, both ends inclusive: IN from before the shift start to the shift end, OUT from
 * the shift start. A company shift takes its times from the policy (OUT may close at 24:00, the next midnight); a
 * school shift of the days before the company rule keeps 120 minutes before and 60 after.
 */
public record PunchWindow(LocalDate date, LocalDateTime inOpens, LocalDateTime inCloses, LocalDateTime outOpens,
        LocalDateTime outCloses) {

    private static final int SCHOOL_IN_OPENS_BEFORE_MIN = 120;
    private static final int SCHOOL_OUT_CLOSES_AFTER_MIN = 60;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    public static PunchWindow of(LocalDate date, TkShift shift, TkPolicy policy) {
        boolean company = shift.isCompany();
        LocalDateTime start = date.atTime(shift.getStartTime());
        LocalDateTime end = date.atTime(shift.getEndTime());
        LocalDateTime opens = start.minusMinutes(company ? policy.getInOpensBeforeMin() : SCHOOL_IN_OPENS_BEFORE_MIN);
        if (opens.isBefore(date.atStartOfDay())) opens = date.atStartOfDay();
        LocalDateTime closes = company ? date.atStartOfDay().plusMinutes(policy.getOutClosesAtMin())
                : end.plusMinutes(SCHOOL_OUT_CLOSES_AFTER_MIN);
        return new PunchWindow(date, opens, end, start, closes.isBefore(end) ? end : closes);
    }

    public LocalDateTime opens(PunchDirection direction) {
        return direction == PunchDirection.IN ? inOpens : outOpens;
    }

    private LocalDateTime closes(PunchDirection direction) {
        return direction == PunchDirection.IN ? inCloses : outCloses;
    }

    /** "HH:mm"; the midnight that ends the day is "24:00". */
    public String hhmm(LocalDateTime time) {
        return time.toLocalDate().isAfter(date) ? "24:00" : time.format(HH_MM);
    }

    /** Why a punch at {@code now} is outside the window, or null when it is inside. */
    public String refusal(PunchDirection direction, LocalDateTime now) {
        String word = direction == PunchDirection.IN ? "vào" : "ra";
        if (now.isBefore(opens(direction))) {
            return "Chưa tới giờ chấm " + word + ", mở từ " + hhmm(opens(direction));
        }
        if (now.isAfter(closes(direction))) {
            return "Đã hết giờ chấm " + word + " (đóng lúc " + hhmm(closes(direction)) + "), liên hệ Phòng đào tạo";
        }
        return null;
    }
}
