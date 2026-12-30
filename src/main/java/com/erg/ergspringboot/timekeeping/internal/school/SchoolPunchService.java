package com.erg.ergspringboot.timekeeping.internal.school;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolInState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolOutState;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchMark;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchOutMark;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchResult;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchRow;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPunchToday;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.SiteView;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.rules.PunchCheck;
import com.erg.ergspringboot.timekeeping.internal.rules.PunchInput;
import com.erg.ergspringboot.timekeeping.internal.rules.PunchValidator;
import com.erg.ergspringboot.timekeeping.internal.rules.SitePolicy;
import com.erg.ergspringboot.timekeeping.internal.schedule.TeacherPeriodReader;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignmentRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The extra punch at the school: what a person sees today, the punch itself and the admin's daily tracking. Nothing here
 * is read by day pay. No method opens a transaction around the timetable read.
 */
@Service
public class SchoolPunchService {

    private static final int MAX_KEY_LENGTH = 100;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    /** A person at a school. */
    private record Key(String userId, String schoolId) {}

    private final TkSchoolAssignmentRepository assignments;
    private final TkSchoolPunchRepository punches;
    private final SchoolDays schoolDays;
    private final TeacherPeriodReader timetable;
    private final WorkContextResolver context;
    private final TkRequestRepository requests;
    private final UserRepository users;
    private final EducationUnitRepository units;
    private final Clock clock;
    private final TransactionTemplate write;

    SchoolPunchService(TkSchoolAssignmentRepository assignments, TkSchoolPunchRepository punches, SchoolDays schoolDays,
            TeacherPeriodReader timetable, WorkContextResolver context, TkRequestRepository requests,
            UserRepository users, EducationUnitRepository units, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.assignments = assignments;
        this.punches = punches;
        this.schoolDays = schoolDays;
        this.timetable = timetable;
        this.context = context;
        this.requests = requests;
        this.users = users;
        this.units = units;
        this.clock = clock;
        this.write = new TransactionTemplate(transactionManager);
    }

    /** Empty for everyone without an assignment, and when the timetable cannot be read: the day punch must not fail. */
    public List<SchoolPunchToday> today(String tenantId, String userId) {
        Instant now = clock.instant();
        LocalDate date = LocalDate.ofInstant(now, WorkContextResolver.ZONE);
        List<TkSchoolAssignment> own = live(tenantId, userId, date);
        if (own.isEmpty()) return List.of();
        List<TeachingPeriod> periods = timetable.published(tenantId, date, date, null, userId).orElse(List.of());
        List<SchoolDay> days = schoolDays.on(tenantId, date, own, periods);
        List<TkSchoolPunch> done = punches.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date);
        Map<String, String> names = schoolNames(tenantId);
        return days.stream().sorted(Comparator.comparing(SchoolDay::start))
                .map(day -> today(tenantId, day, done, names, now))
                .filter(Objects::nonNull).toList();
    }

    private SchoolPunchToday today(String tenantId, SchoolDay day, List<TkSchoolPunch> done, Map<String, String> names,
            Instant now) {
        String schoolId = day.assignment().getSchoolId();
        Optional<TkSchoolPunch> in = find(done, schoolId, IN);
        Optional<TkSchoolPunch> out = find(done, schoolId, OUT);
        if (day.onLeave() || in.isEmpty() && out.isEmpty() && !day.requires(IN) && !day.requires(OUT)) return null;
        List<TkSite> sites = context.activeSites(tenantId, schoolId);
        boolean locked = context.isLocked(tenantId, schoolId, day.date());
        PunchDirection next = out.isPresent() ? null
                : in.isPresent() || now.isAfter(day.closes(IN)) || !day.requires(IN) ? OUT : IN;
        String code = null;
        String reason = null;
        if (locked) {
            code = "PERIOD_LOCKED";
            reason = "Kỳ công đã chốt, liên hệ Phòng đào tạo";
        } else if (out.isPresent()) {
            code = "ALREADY_OUT";
            reason = "Bạn đã chấm ra tại trường hôm nay";
        } else if (sites.isEmpty()) {
            code = "NO_SITE";
            reason = "Trường chưa có địa điểm chấm công";
        } else if (now.isBefore(day.opens(next))) {
            code = "NOT_OPEN_YET";
            reason = outsideWindow(day, next, now);
        } else if (now.isAfter(day.closes(next))) {
            code = "WINDOW_CLOSED";
            reason = outsideWindow(day, next, now);
        }
        PunchDirection reminder = locked || sites.isEmpty() ? null
                : day.due(in.isPresent(), out.isPresent(), now).orElse(null);
        return new SchoolPunchToday(schoolId, names.get(schoolId),
                sites.stream().map(s -> new SiteView(s.getId(), s.getName(), s.getLat().doubleValue(),
                        s.getLng().doubleValue(), s.getRadiusM())).toList(),
                day.start(), day.end(), day.opens(IN), day.closes(IN), day.opens(OUT), day.closes(OUT),
                in.map(p -> new SchoolPunchMark(p.getServerTime(), p.getLateMinutes())).orElse(null),
                out.map(p -> new SchoolPunchOutMark(p.getServerTime())).orElse(null), next, code, reason,
                next == IN ? day.lateMinutes(now) : 0, reminder);
    }

    /** Records one punch at the server clock. The same key, or a second punch of that side, gives the stored one. */
    public SchoolPunchResult punch(String tenantId, String userId, String key, SchoolPunchCommand cmd) {
        requireValid(key, cmd);
        Optional<TkSchoolPunch> replay = punches.findByTenantIdAndUserIdAndIdempotencyKey(tenantId, userId, key);
        if (replay.isPresent()) return result(replay.get(), false);

        Instant now = clock.instant();
        LocalDate date = LocalDate.ofInstant(now, WorkContextResolver.ZONE);
        String schoolId = cmd.schoolId();
        Optional<TkSchoolPunch> stored = find(punches.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date),
                schoolId, cmd.direction());
        if (stored.isPresent()) return result(stored.get(), true);
        List<TkSchoolAssignment> own = live(tenantId, userId, date).stream()
                .filter(a -> a.getSchoolId().equals(schoolId)).toList();
        SchoolDay day = own.isEmpty() ? null
                : schoolDays.on(tenantId, date, own, published(tenantId, date, schoolId, userId)).stream()
                        .filter(d -> !d.onLeave()).findFirst().orElse(null);
        if (day == null) {
            throw unprocessable("ASSIGNMENT_NOT_FOUND", "Hôm nay bạn không phải chấm tại trường này");
        }
        context.requireOpen(tenantId, schoolId, date);
        if (!day.open(cmd.direction(), now)) {
            throw unprocessable("OUTSIDE_PUNCH_WINDOW", outsideWindow(day, cmd.direction(), now));
        }
        Placed placed = place(tenantId, schoolId, cmd);

        TkSchoolPunch punch = new TkSchoolPunch();
        punch.setTenantId(tenantId);
        punch.setAssignmentId(day.assignment().getId());
        punch.setSchoolId(schoolId);
        punch.setUserId(userId);
        punch.setWorkDate(date);
        punch.setDirection(cmd.direction());
        punch.setServerTime(now);
        punch.setSiteId(placed.site().getId());
        punch.setLat(BigDecimal.valueOf(cmd.lat()).setScale(6, RoundingMode.HALF_UP));
        punch.setLng(BigDecimal.valueOf(cmd.lng()).setScale(6, RoundingMode.HALF_UP));
        punch.setAccuracyM((int) Math.round(cmd.accuracyM()));
        punch.setDistanceM(placed.distanceM());
        punch.setFirstStart(day.start());
        punch.setLastEnd(day.end());
        punch.setLateMinutes(cmd.direction() == IN ? day.lateMinutes(now) : 0);
        punch.setIdempotencyKey(key);
        return write.execute(status -> {
            // per person, not per school: a key is unique per person
            requests.advisoryLock("tk-school-punch:" + tenantId + ":" + userId);
            Optional<TkSchoolPunch> sent = punches.findByTenantIdAndUserIdAndIdempotencyKey(tenantId, userId, key);
            if (sent.isPresent()) return result(sent.get(), false);
            Optional<TkSchoolPunch> raced = find(
                    punches.findByTenantIdAndUserIdAndWorkDate(tenantId, userId, date), schoolId, cmd.direction());
            return raced.isPresent() ? result(raced.get(), true) : result(punches.saveAndFlush(punch), false);
        });
    }

    private record Placed(TkSite site, int distanceM) {}

    /** The nearest of the school's sites whose radius holds the reading; a doubtful reading is refused, not kept. */
    private Placed place(String tenantId, String schoolId, SchoolPunchCommand cmd) {
        List<TkSite> sites = context.activeSites(tenantId, schoolId);
        if (sites.isEmpty()) throw unprocessable("NO_SITE", "Trường chưa có địa điểm chấm công");
        if (cmd.lat() == null || cmd.lng() == null) {
            throw unprocessable("LOCATION_REQUIRED", "Chưa lấy được vị trí");
        }
        if (cmd.mockReported()) throw unprocessable("MOCK_LOCATION", "Vị trí nghi giả lập");
        PunchInput reading = new PunchInput(cmd.lat(), cmd.lng(), cmd.accuracyM(), false, false, null);
        Placed best = null;
        int nearest = Integer.MAX_VALUE;
        for (TkSite site : sites) {
            PunchCheck check = PunchValidator.check(reading,
                    new SitePolicy(site.getLat().doubleValue(), site.getLng().doubleValue(), site.getRadiusM(), false));
            if (check.verdict() == PunchStatus.PENDING_REVIEW) {
                throw unprocessable("GPS_TOO_WEAK", "Định vị chưa đủ chính xác, thử lại ở chỗ thoáng");
            }
            nearest = Math.min(nearest, check.distanceM());
            if (check.verdict() == PunchStatus.VALID && (best == null || check.distanceM() < best.distanceM())) {
                best = new Placed(site, check.distanceM());
            }
        }
        if (best == null) {
            throw unprocessable("OUTSIDE_PUNCH_ZONE", "Bạn đang ở ngoài vùng chấm (cách " + nearest + " m)");
        }
        return best;
    }

    /**
     * One row per person and school of the day; a punched row is kept whatever the timetable says now. A school with no
     * active site cannot be punched at, so an unpunched side there has no state.
     */
    public List<SchoolPunchRow> tracking(String tenantId, SchoolScope scope, LocalDate date, String schoolId) {
        if (schoolId != null) scope.require(schoolId);
        Instant now = clock.instant();
        List<TkSchoolAssignment> rows = assignments
                .findByTenantIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(tenantId, date, date).stream()
                .filter(a -> shown(scope, schoolId, a.getSchoolId())).toList();
        List<TkSchoolPunch> done = punches.findByTenantIdAndWorkDate(tenantId, date).stream()
                .filter(p -> shown(scope, schoolId, p.getSchoolId())).toList();
        List<SchoolDay> days = rows.isEmpty() ? List.of()
                : schoolDays.on(tenantId, date, rows, published(tenantId, date, schoolId, null));
        Map<Key, SchoolDay> byKey = days.stream().collect(Collectors.toMap(
                d -> new Key(d.assignment().getUserId(), d.assignment().getSchoolId()), d -> d));
        Set<Key> keys = new LinkedHashSet<>(byKey.keySet());
        done.forEach(p -> keys.add(new Key(p.getUserId(), p.getSchoolId())));
        if (keys.isEmpty()) return List.of();
        Map<String, String> people = users
                .findByTenantIdAndIdInAnyStatus(tenantId, keys.stream().map(Key::userId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(u -> u.getId(), u -> u.getFullName(), (a, b) -> a));
        Map<String, String> schools = schoolNames(tenantId);
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi"));
        return keys.stream().map(k -> row(k, date, byKey.get(k), done, people.get(k.userId()),
                        schools.get(k.schoolId()), context.activeSites(tenantId, k.schoolId()).isEmpty(), now))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(SchoolPunchRow::schoolName, Comparator.nullsLast(vietnamese))
                        .thenComparing(SchoolPunchRow::name, Comparator.nullsLast(vietnamese)))
                .toList();
    }

    private static boolean shown(SchoolScope scope, String wanted, String schoolId) {
        return wanted == null ? scope.allows(schoolId) : wanted.equals(schoolId);
    }

    private static SchoolPunchRow row(Key key, LocalDate date, SchoolDay day, List<TkSchoolPunch> done, String name,
            String schoolName, boolean noSite, Instant now) {
        List<TkSchoolPunch> own = done.stream().filter(p -> p.getUserId().equals(key.userId())).toList();
        TkSchoolPunch in = find(own, key.schoolId(), IN).orElse(null);
        TkSchoolPunch out = find(own, key.schoolId(), OUT).orElse(null);
        TkSchoolPunch punched = out != null ? out : in;
        boolean onLeave = day != null && day.onLeave();
        if (punched == null && !onLeave && !day.requires(IN) && !day.requires(OUT)) return null;
        SchoolInState inState = null;
        SchoolOutState outState = null;
        if (!onLeave) {
            if (in != null) {
                inState = in.getLateMinutes() > 0 ? SchoolInState.LATE : SchoolInState.ON_TIME;
            } else if (day != null && day.requires(IN) && !noSite) {
                inState = now.isBefore(day.opens(IN)) ? SchoolInState.NOT_OPEN
                        : now.isAfter(day.closes(IN)) ? SchoolInState.MISSING : SchoolInState.PENDING;
            }
            if (out != null) {
                outState = SchoolOutState.DONE;
            } else if (day != null && day.requires(OUT) && !noSite) {
                outState = now.isBefore(day.opens(OUT)) ? SchoolOutState.NOT_OPEN
                        : now.isAfter(day.closes(OUT)) ? SchoolOutState.MISSING : SchoolOutState.PENDING;
            }
        }
        return new SchoolPunchRow(date, key.userId(), name, key.schoolId(), schoolName,
                punched != null ? punched.getFirstStart() : day.start(),
                punched != null ? punched.getLastEnd() : day.end(),
                in == null ? null : in.getServerTime(), out == null ? null : out.getServerTime(),
                in == null ? 0 : in.getLateMinutes(), inState, outState, onLeave);
    }

    private SchoolPunchResult result(TkSchoolPunch p, boolean already) {
        String site = context.activeSites(p.getTenantId(), p.getSchoolId()).stream()
                .filter(s -> s.getId().equals(p.getSiteId())).map(TkSite::getName).findFirst().orElse(null);
        String side = p.getDirection() == IN ? "Đã chấm vào" : "Đã chấm ra";
        String message = already
                ? side + " lúc " + p.getServerTime().atZone(WorkContextResolver.ZONE).format(HH_MM)
                : p.getLateMinutes() > 0 ? side + ", trễ " + p.getLateMinutes() + " phút" : side;
        return new SchoolPunchResult(p.getDirection(), p.getServerTime(), p.getLateMinutes(), site, p.getDistanceM(),
                already, message);
    }

    private static String outsideWindow(SchoolDay day, PunchDirection direction, Instant now) {
        String side = direction == IN ? "chấm vào" : "chấm ra";
        return now.isBefore(day.opens(direction))
                ? "Chưa tới giờ " + side + ", mở lúc " + day.opens(direction).atZone(WorkContextResolver.ZONE).format(HH_MM)
                : "Đã hết giờ " + side;
    }

    private List<TkSchoolAssignment> live(String tenantId, String userId, LocalDate date) {
        return assignments.findByTenantIdAndUserIdAndStartsOnLessThanEqualAndEndsOnGreaterThanEqual(tenantId, userId,
                date, date).stream().filter(a -> a.getStoppedAt() == null).toList();
    }

    private List<TeachingPeriod> published(String tenantId, LocalDate date, String schoolId, String userId) {
        return timetable.published(tenantId, date, date, schoolId, userId)
                .orElseThrow(() -> new TimekeepingException(HttpStatus.SERVICE_UNAVAILABLE, "SCHEDULE_UNAVAILABLE",
                        "Không đọc được lịch dạy, thử lại sau"));
    }

    private Map<String, String> schoolNames(String tenantId) {
        return units.findByTenantIdOrderByNameAsc(tenantId).stream()
                .collect(Collectors.toMap(EducationUnit::getId, EducationUnit::getName, (a, b) -> a, LinkedHashMap::new));
    }

    private static Optional<TkSchoolPunch> find(List<TkSchoolPunch> done, String schoolId, PunchDirection direction) {
        return done.stream().filter(p -> p.getSchoolId().equals(schoolId) && p.getDirection() == direction).findFirst();
    }

    private static void requireValid(String key, SchoolPunchCommand cmd) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new TimekeepingException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED",
                    "Thiếu hoặc sai header Idempotency-Key");
        }
        if (cmd == null || cmd.schoolId() == null || cmd.direction() == null
                || cmd.lat() != null && !(Double.isFinite(cmd.lat()) && Math.abs(cmd.lat()) <= 90)
                || cmd.lng() != null && !(Double.isFinite(cmd.lng()) && Math.abs(cmd.lng()) <= 180)
                || cmd.accuracyM() != null && !(Double.isFinite(cmd.accuracyM()) && cmd.accuracyM() >= 0)) {
            throw new TimekeepingException(HttpStatus.BAD_REQUEST, "INVALID_PUNCH", "Dữ liệu chấm không hợp lệ");
        }
    }

    private static TimekeepingException unprocessable(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.UNPROCESSABLE_ENTITY, code, messageVi);
    }
}
