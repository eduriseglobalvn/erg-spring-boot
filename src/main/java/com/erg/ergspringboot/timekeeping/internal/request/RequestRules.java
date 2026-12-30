package com.erg.ergspringboot.timekeeping.internal.request;

import com.erg.ergspringboot.timekeeping.DayPart;
import com.erg.ergspringboot.timekeeping.DayStatus;
import com.erg.ergspringboot.timekeeping.ExplanationReason;
import com.erg.ergspringboot.timekeeping.LeaveKind;
import com.erg.ergspringboot.timekeeping.Missing;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.TimekeepingRequestViews.RequestCommand;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchWindow;
import com.erg.ergspringboot.timekeeping.internal.schedule.ShiftRules;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPolicy;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Request rules. {@link #apply} = shape checks (400) for drafts and submit; {@link #checkForSubmit} = business
 * checks at submit: locked month (409), overlap (409), workdays and annual balance (422), explanation window,
 * missing-punch day, monthly limit and proposed OUT (422). Days are always counted here, never taken from a client.
 */
@Component
class RequestRules {

    static final int MAX_SPAN_DAYS = 31;
    private static final BigDecimal HALF_DAY = new BigDecimal("0.5");
    static final int NOTE_MAX = 1000;
    static final int FORM_NAME_MAX = 255;

    private final WorkContextResolver context;
    private final LeaveBalanceService balance;
    private final TkRequestRepository requests;
    private final TkDayRepository days;
    private final TkPunchRepository punches;
    private final Clock clock;

    RequestRules(WorkContextResolver context, LeaveBalanceService balance, TkRequestRepository requests,
            TkDayRepository days, TkPunchRepository punches, Clock clock) {
        this.context = context;
        this.balance = balance;
        this.requests = requests;
        this.days = days;
        this.punches = punches;
        this.clock = clock;
    }

    /** Copies the command onto the request, keeping only the fields of its type. */
    static void apply(TkRequest r, RequestCommand c) {
        if (c == null || c.type() == null) throw bad("INVALID_TYPE", "Chọn loại đơn");
        String note = c.note() == null || c.note().isBlank() ? null : c.note().strip();
        if (note != null && note.length() > NOTE_MAX) throw bad("NOTE_TOO_LONG", "Ghi chú tối đa 1000 ký tự");
        r.setType(c.type());
        r.setNote(note);
        r.setLeaveKind(null);
        r.setFromDate(null);
        r.setToDate(null);
        r.setPart(DayPart.FULL);
        r.setWorkDate(null);
        r.setProposedIn(null);
        r.setProposedOut(null);
        r.setExplanationReason(null);
        r.setDays(null);
        if (c.type() == RequestType.EXPLANATION) {
            if (c.workDate() == null) throw bad("INVALID_DATE", "Chọn ngày giải trình");
            if (c.explanationReason() == null) {
                // a late arrival or early leave: the note is the reason, the server fills in the punched times at submit
                if (note == null || c.proposedIn() != null || c.proposedOut() != null) {
                    throw bad("INVALID_REASON", "Chọn lý do thiếu chấm công, hoặc ghi lý do đi muộn, về sớm");
                }
                r.setWorkDate(c.workDate());
                return;
            }
            boolean needsTime = c.explanationReason() == ExplanationReason.FORGOT || c.explanationReason() == ExplanationReason.DEVICE;
            if (needsTime && c.proposedOut() == null && c.proposedIn() == null) {
                throw bad("PROPOSED_OUT_REQUIRED", "Chọn giờ vào hoặc giờ ra đề nghị");
            }
            r.setWorkDate(c.workDate());
            r.setExplanationReason(c.explanationReason());
            r.setProposedIn(c.proposedIn());
            r.setProposedOut(c.proposedOut());
            return;
        }
        if (c.fromDate() == null || c.toDate() == null) throw bad("INVALID_DATE", "Chọn ngày bắt đầu và kết thúc");
        if (c.fromDate().isAfter(c.toDate())) throw bad("INVALID_RANGE", "Ngày kết thúc phải sau ngày bắt đầu");
        if (ChronoUnit.DAYS.between(c.fromDate(), c.toDate()) >= MAX_SPAN_DAYS) {
            throw bad("RANGE_TOO_LONG", "Mỗi đơn tối đa 31 ngày");
        }
        r.setFromDate(c.fromDate());
        r.setToDate(c.toDate());
        if (c.type() == RequestType.LEAVE) {
            if (c.leaveKind() == null) throw bad("INVALID_LEAVE_KIND", "Chọn loại nghỉ");
            DayPart part = c.part() == null ? DayPart.FULL : c.part();
            if (part != DayPart.FULL && !c.fromDate().equals(c.toDate())) {
                throw bad("INVALID_PART", "Nghỉ buổi sáng hoặc buổi chiều chỉ áp dụng cho một ngày");
            }
            r.setLeaveKind(c.leaveKind());
            r.setPart(part);
        } else if (note == null) {
            throw bad("NOTE_REQUIRED", "Nhập lý do");
        }
    }

    /**
     * The name to keep for an uploaded leave form. Only Word files: the type is told by the magic bytes (.docx is a
     * zip, .doc an OLE2 file), never by the client's content type.
     */
    static String wordFileName(String original, byte[] bytes) {
        String name = original == null ? "" : original.substring(Math.max(original.lastIndexOf('/'),
                original.lastIndexOf(92)) + 1).strip(); // 92 = backslash
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        boolean docx = lower.endsWith(".docx") && startsWith(bytes, 0x50, 0x4B, 0x03, 0x04);
        boolean doc = lower.endsWith(".doc") && startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0);
        if (!docx && !doc) throw bad("INVALID_FORM", "Đơn phải là file Word (.docx hoặc .doc)");
        return name.length() > FORM_NAME_MAX ? name.substring(name.length() - FORM_NAME_MAX) : name;
    }

    private static boolean startsWith(byte[] bytes, int... magic) {
        if (bytes == null || bytes.length < magic.length) return false;
        for (int i = 0; i < magic.length; i++) if ((bytes[i] & 0xFF) != magic[i]) return false;
        return true;
    }

    /** Sets {@code days} (ranged types). The request already passed {@link #apply}. */
    void checkForSubmit(TkRequest r) {
        if (r.getType() == RequestType.LEAVE && r.getFormFileName() == null) {
            throw unprocessable("FORM_REQUIRED", "Tải lên đơn xin nghỉ phép (file Word) trước khi gửi");
        }
        boolean explanation = r.getType() == RequestType.EXPLANATION;
        LocalDate from = explanation ? r.getWorkDate() : r.getFromDate();
        LocalDate to = explanation ? r.getWorkDate() : r.getToDate();
        for (YearMonth m = YearMonth.from(from); !m.isAfter(YearMonth.from(to)); m = m.plusMonths(1)) {
            context.requireOpen(r.getTenantId(), r.getSchoolId(), m.atDay(1));
        }
        List<TkRequest> others = requests.findActiveTouching(r.getTenantId(), r.getUserId(), r.getId(), from, to);
        if (r.explainsTiming()) claimTiming(r, others);
        if (others.stream().anyMatch(other -> overlaps(r, other))) {
            throw new TimekeepingException(HttpStatus.CONFLICT, "REQUEST_OVERLAP", "Đã có đơn khác trùng thời gian này");
        }
        if (explanation) {
            checkExplanation(r);
            return;
        }
        requireSplittable(r.getTenantId(), r.getSchoolId(), from, r.getPart());
        BigDecimal counted = balance.countDays(r.getTenantId(), r.getSchoolId(), from, to, r.getPart());
        if (counted.signum() == 0) {
            throw unprocessable("NO_WORKDAYS", "Khoảng ngày đã chọn không có ngày làm việc");
        }
        r.setDays(counted.setScale(1, RoundingMode.HALF_UP));
        if (r.getType() == RequestType.LEAVE && r.getLeaveKind() == LeaveKind.ANNUAL) checkAnnualBalance(r);
    }

    /** A company shift worth half a day has no morning / afternoon half to take. */
    void requireSplittable(String tenantId, String schoolId, LocalDate date, DayPart part) {
        if (part == DayPart.FULL) return;
        if (context.shiftFor(tenantId, schoolId, date)
                .filter(s -> ShiftRules.leaveUnits(s).compareTo(HALF_DAY) <= 0).isPresent()) {
            throw unprocessable("SHIFT_NOT_SPLITTABLE", "Ca này chỉ 0,5 công nên không nghỉ nửa buổi được, hãy chọn cả ngày");
        }
    }

    /**
     * A late / early explanation covers what the day shows now and nobody explained yet: {@code proposedIn} holds the
     * late arrival, {@code proposedOut} the early leave. An early leave after this one was sent needs its own.
     */
    private void claimTiming(TkRequest r, List<TkRequest> others) {
        LocalDate date = r.getWorkDate();
        TkDay day = days.findByTenantIdAndUserIdAndWorkDate(r.getTenantId(), r.getUserId(), date)
                .filter(d -> d.getStatus() == DayStatus.LATE_EARLY)
                .orElseThrow(() -> unprocessable("NOT_LATE_EARLY", "Ngày này không đi muộn hay về sớm"));
        TkShift shift = context.shiftFor(r.getTenantId(), r.getSchoolId(), date)
                .orElseThrow(() -> unprocessable("NO_SHIFT", "Ngày này không có ca làm việc"));
        List<TkRequest> timing = others.stream().filter(o -> o.explainsTiming() && date.equals(o.getWorkDate())).toList();
        boolean late = day.getLateMinutes() > 0 && timing.stream().allMatch(o -> o.getProposedIn() == null);
        boolean early = day.getEarlyMinutes() > 0 && timing.stream().allMatch(o -> o.getProposedOut() == null);
        if (!late && !early) {
            throw new TimekeepingException(HttpStatus.CONFLICT, "REQUEST_OVERLAP", "Bạn đã gửi giải trình cho ngày này");
        }
        r.setProposedIn(late ? shift.getStartTime().plusMinutes(day.getLateMinutes()) : null);
        r.setProposedOut(early ? shift.getEndTime().minusMinutes(day.getEarlyMinutes()) : null);
    }

    /** Explanations only clash with explanations of the same day; ranges with ranges, except AM vs PM of one day. */
    static boolean overlaps(TkRequest r, TkRequest other) {
        boolean explanation = r.getType() == RequestType.EXPLANATION;
        if (explanation != (other.getType() == RequestType.EXPLANATION)) return false;
        if (r.explainsTiming() || other.explainsTiming()) return false; // claimTiming settles these
        if (explanation) return Objects.equals(r.getWorkDate(), other.getWorkDate());
        boolean halves = r.getPart() != DayPart.FULL && other.getPart() != DayPart.FULL;
        return !(halves && r.getFromDate().equals(other.getFromDate()) && r.getPart() != other.getPart());
    }

    /** Checked per calendar year the leave touches; the available balance already excludes other pending leave. */
    private void checkAnnualBalance(TkRequest r) {
        for (YearBalance year : annualByYear(r.getTenantId(), r.getUserId(), r.getSchoolId(), r.getFromDate(),
                r.getToDate(), r.getPart(), r.getId())) {
            if (year.wanted().compareTo(year.available()) > 0) {
                throw unprocessable("INSUFFICIENT_LEAVE",
                        "Phép năm còn " + vi(year.available()) + " ngày, không đủ cho " + vi(year.wanted()) + " ngày");
            }
        }
    }

    /** Annual leave wanted vs available (other pending leave taken out, floored at 0) per year the range touches. */
    record YearBalance(int year, BigDecimal wanted, BigDecimal available) {}

    List<YearBalance> annualByYear(String tenantId, String userId, String schoolId, LocalDate start, LocalDate end,
            DayPart part, String excludeRequestId) {
        List<YearBalance> years = new ArrayList<>();
        for (int year = start.getYear(); year <= end.getYear(); year++) {
            LocalDate from = max(start, LocalDate.of(year, 1, 1));
            LocalDate to = min(end, LocalDate.of(year, 12, 31));
            BigDecimal wanted = balance.countDays(tenantId, schoolId, from, to, from.equals(to) ? part : DayPart.FULL);
            BigDecimal available = balance.availableAnnual(tenantId, userId, year, excludeRequestId).max(BigDecimal.ZERO);
            years.add(new YearBalance(year, wanted, available));
        }
        return years;
    }

    private void checkExplanation(TkRequest r) {
        LocalDate date = r.getWorkDate();
        TkPolicy policy = context.policyFor(r.getTenantId(), r.getSchoolId(), date);
        LocalDate today = LocalDate.now(clock.withZone(WorkContextResolver.ZONE));
        if (ChronoUnit.DAYS.between(date, today) > policy.getExplanationWindowDays()) {
            throw unprocessable("EXPLANATION_WINDOW",
                    "Chỉ giải trình trong " + policy.getExplanationWindowDays() + (r.explainsTiming() ? " ngày trở lại" : " ngày kể từ ngày thiếu"));
        }
        // changes no công, only the minutes taken off: it uses up none of the month's explanations
        if (r.explainsTiming()) return;
        TkDay day = days.findByTenantIdAndUserIdAndWorkDate(r.getTenantId(), r.getUserId(), date)
                .filter(d -> d.getStatus() == DayStatus.MISSING_PUNCH)
                .orElseThrow(() -> unprocessable("NOT_MISSING_PUNCH", "Ngày này không thiếu chấm công"));
        YearMonth month = YearMonth.from(date);
        long used = requests.countActiveExplanations(r.getTenantId(), r.getUserId(), month.atDay(1), month.atEndOfMonth());
        if (used >= policy.getExplanationsPerMonth()) {
            throw unprocessable("EXPLANATION_LIMIT",
                    "Đã dùng hết " + policy.getExplanationsPerMonth() + " lượt giải trình tháng này");
        }
        // every reason needs the missing time, else approval would change nothing and still use up a monthly explanation
        if (day.getMissing() == Missing.IN) {
            if (r.getProposedIn() == null) throw unprocessable("PROPOSED_IN_REQUIRED", "Chọn giờ vào đề nghị");
            r.setProposedOut(null); // the OUT punch exists and wins
            checkProposedIn(r, day);
            return;
        }
        r.setProposedIn(null);
        if (r.getProposedOut() == null) throw unprocessable("PROPOSED_OUT_REQUIRED", "Chọn giờ ra đề nghị");
        checkProposedOut(r, day);
    }

    /** Inside the IN punch window and before the OUT punch. */
    private void checkProposedIn(TkRequest r, TkDay day) {
        LocalDate date = r.getWorkDate();
        TkShift shift = context.shiftFor(r.getTenantId(), r.getSchoolId(), date)
                .orElseThrow(() -> unprocessable("NO_SHIFT", "Ngày này không có ca làm việc"));
        PunchWindow window = PunchWindow.of(date, shift, context.policyFor(r.getTenantId(), r.getSchoolId(), date));
        LocalDateTime out = day.getOutPunchId() == null ? window.inCloses() : punches.findById(day.getOutPunchId())
                .map(p -> LocalDateTime.ofInstant(p.getServerTime(), WorkContextResolver.ZONE)).orElse(window.inCloses());
        LocalDateTime latest = out.isBefore(window.inCloses()) ? out : window.inCloses();
        LocalDateTime proposed = date.atTime(r.getProposedIn());
        if (proposed.isBefore(window.inOpens()) || !proposed.isBefore(latest)) {
            throw unprocessable("INVALID_PROPOSED_IN", "Giờ vào đề nghị phải từ " + window.hhmm(window.inOpens())
                    + " và trước " + window.hhmm(latest));
        }
    }

    /** Inside the OUT punch window and after the IN punch. */
    private void checkProposedOut(TkRequest r, TkDay day) {
        LocalDate date = r.getWorkDate();
        TkShift shift = context.shiftFor(r.getTenantId(), r.getSchoolId(), date)
                .orElseThrow(() -> unprocessable("NO_SHIFT", "Ngày này không có ca làm việc"));
        PunchWindow window = PunchWindow.of(date, shift, context.policyFor(r.getTenantId(), r.getSchoolId(), date));
        LocalTime earliest = day.getInPunchId() == null ? shift.getStartTime() : punches.findById(day.getInPunchId())
                .map(p -> LocalTime.ofInstant(p.getServerTime(), WorkContextResolver.ZONE))
                .filter(in -> in.isAfter(shift.getStartTime())).orElse(shift.getStartTime());
        LocalTime out = r.getProposedOut();
        LocalDateTime proposed = date.atTime(out);
        if (!out.isAfter(earliest) || proposed.isAfter(window.outCloses())) {
            LocalDateTime latest = window.outCloses().toLocalDate().isAfter(date) ? date.atTime(23, 59)
                    : window.outCloses();
            throw unprocessable("INVALID_PROPOSED_OUT",
                    "Giờ ra đề nghị phải sau giờ vào và không muộn hơn " + window.hhmm(latest));
        }
    }

    /** 1.5 -> "1,5", 2.0 -> "2". */
    static String vi(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    static TimekeepingException bad(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.BAD_REQUEST, code, messageVi);
    }

    static TimekeepingException unprocessable(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.UNPROCESSABLE_CONTENT, code, messageVi);
    }
}
