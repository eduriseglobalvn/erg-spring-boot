package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.TimekeepingException.unprocessable;

import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignment;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentCommand;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolAssignmentStatus;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolCandidate;
import com.erg.ergspringboot.timekeeping.SchoolPunchViews.SchoolPeriodOptions;
import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment.Slot;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignmentRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.text.Collator;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin assignments of the extra punch at the school. The admin's school scope is checked here, and the person must
 * punch and teach at that school. A started assignment never changes its past: new slots apply from tomorrow.
 */
@Service
@Transactional(readOnly = true)
public class SchoolAssignmentService {

    private static final String TARGET = "SCHOOL_ASSIGNMENT";
    private static final int MAX_SPAN_DAYS = 366;
    private static final int MAX_SLOTS = 30;

    private final TkSchoolAssignmentRepository assignments;
    private final SchoolAssignmentViews views;
    private final WorkContextResolver context;
    private final UserRepository users;
    private final TkRequestRepository requests;
    private final AdminSupport support;

    SchoolAssignmentService(TkSchoolAssignmentRepository assignments, SchoolAssignmentViews views,
            WorkContextResolver context, UserRepository users, TkRequestRepository requests, AdminSupport support) {
        this.assignments = assignments;
        this.views = views;
        this.context = context;
        this.users = users;
        this.requests = requests;
        this.support = support;
    }

    public List<SchoolAssignment> list(String tenantId, SchoolScope scope, String schoolId, String userId,
            SchoolAssignmentStatus status) {
        String only = schoolId == null ? null : support.requireSchool(tenantId, scope, schoolId).getId();
        LocalDate today = support.today();
        return views.of(tenantId, assignments.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .filter(a -> only == null ? scope.allows(a.getSchoolId()) : only.equals(a.getSchoolId()))
                .filter(a -> userId == null || userId.equals(a.getUserId()))
                .filter(a -> status == null || SchoolAssignmentViews.status(a, today) == status)
                .toList());
    }

    /** Those who punch and teach at the school in the next four weeks. */
    public List<SchoolCandidate> candidates(String tenantId, SchoolScope scope, String schoolId) {
        String school = support.requireSchool(tenantId, scope, schoolId).getId();
        LocalDate today = support.today();
        Set<String> punching = punching(tenantId, today);
        Map<String, String> names = new LinkedHashMap<>();
        views.published(tenantId, school, null, today, today.plusDays(SchoolAssignmentViews.WINDOW_DAYS - 1))
                .forEach(p -> names.putIfAbsent(p.teacherUserId(), p.teacherName()));
        Collator vietnamese = Collator.getInstance(Locale.forLanguageTag("vi"));
        return names.entrySet().stream().filter(e -> punching.contains(e.getKey()))
                .map(e -> new SchoolCandidate(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(SchoolCandidate::userName, vietnamese))
                .toList();
    }

    /** {@code from}: the assignment's first day, when it is in the future. */
    public SchoolPeriodOptions periodOptions(String tenantId, SchoolScope scope, String userId, String schoolId,
            LocalDate from) {
        String school = support.requireSchool(tenantId, scope, schoolId).getId();
        LocalDate today = support.today();
        requirePunching(tenantId, userId, today);
        return new SchoolPeriodOptions(!context.activeSites(tenantId, school).isEmpty(),
                views.options(tenantId, school, userId, from == null || from.isBefore(today) ? today : from).stream()
                        .map(s -> SchoolAssignmentViews.view(s, false)).toList());
    }

    @Transactional
    public SchoolAssignment create(String tenantId, SchoolScope scope, String actorId, SchoolAssignmentCommand c) {
        LocalDate today = support.today();
        String school = validate(tenantId, scope, c, today);
        requireDates(c.from(), c.to(), today);
        TkSchoolAssignment row = row(tenantId, actorId, school, c.userId(),
                picked(c.slotIds(), views.options(tenantId, school, c.userId(), c.from()), List.of()), c.from(), c.to());
        requireNoOverlap(row, null);
        return saved(tenantId, actorId, "CREATE_SCHOOL_ASSIGNMENT", null, assignments.saveAndFlush(row));
    }

    @Transactional
    public SchoolAssignment update(String tenantId, SchoolScope scope, String actorId, String id,
            SchoolAssignmentCommand c) {
        LocalDate today = support.today();
        TkSchoolAssignment row = running(tenantId, scope, id, today);
        Map<String, Object> before = summary(row);
        String school = validate(tenantId, scope, c, today);
        boolean started = !row.getStartsOn().isAfter(today);
        if (!started) {
            requireDates(c.from(), c.to(), today);
            boolean same = row.getUserId().equals(c.userId()) && row.getSchoolId().equals(school);
            // slots the row holds are the person's own: another person or school starts from the timetable only
            List<Slot> slots = picked(c.slotIds(), views.options(tenantId, school, c.userId(), c.from()),
                    same ? row.getSlots() : List.of());
            if (!same) row.setContinuesId(null);
            // starting today, it is asked for from this moment like a new row
            if (c.from().equals(today)) row.setCreatedAt(now());
            row.setSchoolId(school);
            row.setUserId(c.userId());
            row.setSlots(slots);
            row.setStartsOn(c.from());
            row.setEndsOn(c.to());
            requireNoOverlap(row, null);
            return saved(tenantId, actorId, "UPDATE_SCHOOL_ASSIGNMENT", before, assignments.saveAndFlush(row));
        }
        if (!row.getUserId().equals(c.userId()) || !row.getSchoolId().equals(school)) {
            throw AdminSupport.bad("INVALID_USERS", "Lượt gán đã bắt đầu, không đổi được người hoặc trường");
        }
        if (!row.getStartsOn().equals(c.from()) || c.to() == null || c.to().isBefore(today)
                || ChronoUnit.DAYS.between(c.from(), c.to()) > MAX_SPAN_DAYS) {
            throw badRange();
        }
        Set<String> current = row.getSlots().stream().map(Slot::slotId).collect(Collectors.toSet());
        if (current.equals(Set.copyOf(c.slotIds()))) {
            row.setEndsOn(c.to());
            requireNoOverlap(row, null);
            return saved(tenantId, actorId, "UPDATE_SCHOOL_ASSIGNMENT", before, assignments.saveAndFlush(row));
        }
        LocalDate tomorrow = today.plusDays(1);
        if (c.to().isBefore(tomorrow)) throw badRange();
        TkSchoolAssignment next = row(tenantId, actorId, school, c.userId(),
                picked(c.slotIds(), views.options(tenantId, school, c.userId(), tomorrow), row.getSlots()), tomorrow, c.to());
        next.setContinuesId(row.getId());
        requireNoOverlap(next, row.getId());
        row.setEndsOn(today);
        assignments.save(row);
        return saved(tenantId, actorId, "UPDATE_SCHOOL_ASSIGNMENT", before, assignments.saveAndFlush(next));
    }

    /**
     * At once, with the rows its slot changes opened and, on the day of the split, the row it continues (not one whose
     * end was moved on since). Locks rows first (the older one before the newer), then the person, as update does.
     */
    @Transactional
    public SchoolAssignment stop(String tenantId, SchoolScope scope, String actorId, String id) {
        LocalDate today = support.today();
        Optional<TkSchoolAssignment> before = assignments.findContinuedId(id, tenantId)
                .flatMap(older -> assignments.lockByIdAndTenantId(older, tenantId));
        TkSchoolAssignment row = running(tenantId, scope, id, today);
        List<TkSchoolAssignment> chain = new ArrayList<>(List.of(row));
        for (int i = 0; i < chain.size(); i++) {
            chain.addAll(assignments.findByTenantIdAndContinuesId(tenantId, chain.get(i).getId()));
        }
        before.filter(a -> a.getId().equals(row.getContinuesId()) && a.getEndsOn().equals(today)).ifPresent(chain::add);
        requests.advisoryLock(lockKey(row));
        OffsetDateTime now = now();
        List<TkSchoolAssignment> ending = chain.stream().filter(a -> a.getStoppedAt() == null).toList();
        ending.forEach(a -> {
            a.setStoppedAt(now);
            a.setStoppedBy(actorId);
            support.audit(tenantId, actorId, "STOP_SCHOOL_ASSIGNMENT", TARGET, a.getId(), Map.of());
        });
        assignments.saveAllAndFlush(ending);
        return views.of(tenantId, List.of(row)).getFirst();
    }

    private TkSchoolAssignment running(String tenantId, SchoolScope scope, String id, LocalDate today) {
        TkSchoolAssignment row = assignments.lockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> AdminSupport.notFound("Không tìm thấy lượt gán"));
        scope.require(row.getSchoolId());
        if (!SchoolAssignmentViews.isLive(row, today)) {
            throw AdminSupport.conflict("ASSIGNMENT_STOPPED", "Lượt gán đã dừng hoặc đã hết hạn");
        }
        return row;
    }

    /** The school of the command after the person, the school, the site and the slot list are checked. */
    private String validate(String tenantId, SchoolScope scope, SchoolAssignmentCommand c, LocalDate today) {
        if (c == null || c.userId() == null || c.userId().isBlank()) {
            throw AdminSupport.bad("INVALID_USERS", "Chọn một người");
        }
        String school = support.requireSchool(tenantId, scope, c.schoolId()).getId();
        if (c.slotIds() == null || c.slotIds().isEmpty() || c.slotIds().size() > MAX_SLOTS
                || c.slotIds().stream().anyMatch(id -> id == null || id.isBlank())
                || c.slotIds().stream().distinct().count() != c.slotIds().size()) {
            throw badSlots();
        }
        requirePunching(tenantId, c.userId(), today);
        if (context.activeSites(tenantId, school).isEmpty()) {
            throw unprocessable("SCHOOL_HAS_NO_SITE", "Trường này chưa có địa điểm chấm công");
        }
        return school;
    }

    private static void requireDates(LocalDate from, LocalDate to, LocalDate today) {
        if (from == null || to == null || from.isBefore(today) || to.isBefore(from)
                || ChronoUnit.DAYS.between(from, to) > MAX_SPAN_DAYS) {
            throw badRange();
        }
    }

    private Set<String> punching(String tenantId, LocalDate date) {
        return Set.copyOf(users.findActiveUserIdsHoldingPermission(tenantId, AdminSupport.SELF, date));
    }

    private void requirePunching(String tenantId, String userId, LocalDate today) {
        if (!punching(tenantId, today).contains(userId)) {
            throw unprocessable("USER_CANNOT_PUNCH", "Người này không có quyền chấm công");
        }
    }

    /** The picked slots: from the timetable, else as the row already holds them (a slot that has gone missing). */
    private static List<Slot> picked(List<String> slotIds, List<Slot> options, List<Slot> held) {
        if (options.isEmpty()) {
            throw unprocessable("NO_PERIODS_AT_SCHOOL", "Người này chưa có tiết dạy đã công bố ở trường này");
        }
        Map<String, Slot> known = new HashMap<>();
        held.forEach(s -> known.put(s.slotId(), s));
        options.forEach(s -> known.put(s.slotId(), s));
        if (!known.keySet().containsAll(slotIds)) throw badSlots();
        return slotIds.stream().map(known::get)
                .sorted(Comparator.comparingInt(Slot::weekday).thenComparing(Slot::start))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private TkSchoolAssignment row(String tenantId, String actorId, String school, String userId, List<Slot> slots,
            LocalDate from, LocalDate to) {
        TkSchoolAssignment row = new TkSchoolAssignment();
        row.setTenantId(tenantId);
        row.setSchoolId(school);
        row.setUserId(userId);
        row.setSlots(slots);
        row.setStartsOn(from);
        row.setEndsOn(to);
        row.setCreatedBy(actorId);
        // the app clock: a punch whose window closed before this moment is not asked for
        row.setCreatedAt(now());
        return row;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(support.clock().instant(), WorkContextResolver.ZONE);
    }

    /** One assignment per person, school and day; a stopped one no longer holds the day it was stopped. */
    private void requireNoOverlap(TkSchoolAssignment row, String replacedId) {
        requests.advisoryLock(lockKey(row));
        boolean overlaps = assignments
                .findByTenantIdAndUserIdAndSchoolId(row.getTenantId(), row.getUserId(), row.getSchoolId()).stream()
                .filter(a -> !a.getId().equals(row.getId()) && !a.getId().equals(replacedId))
                .anyMatch(a -> SchoolAssignmentViews.shareADay(a, row));
        if (overlaps) {
            throw AdminSupport.conflict("ASSIGNMENT_OVERLAP", "Người này đã có lượt gán ở trường này trong thời gian đó");
        }
    }

    private static String lockKey(TkSchoolAssignment a) {
        return "tk-school:" + a.getTenantId() + ":" + a.getUserId() + ":" + a.getSchoolId();
    }

    private SchoolAssignment saved(String tenantId, String actorId, String action, Map<String, Object> before,
            TkSchoolAssignment row) {
        support.auditChange(tenantId, actorId, action, TARGET, row.getId(), before, summary(row));
        return views.of(tenantId, List.of(row)).getFirst();
    }

    private static Map<String, Object> summary(TkSchoolAssignment a) {
        return Map.of("userId", a.getUserId(), "schoolId", a.getSchoolId(), "from", a.getStartsOn().toString(),
                "to", a.getEndsOn().toString(), "slotIds", a.getSlots().stream().map(Slot::slotId).toList());
    }

    private static TimekeepingException badRange() {
        return AdminSupport.bad("INVALID_DATE_RANGE", "Khoảng ngày không hợp lệ");
    }
    private static TimekeepingException badSlots() {
        return AdminSupport.bad("INVALID_SLOTS", "Chọn từ 1 đến 30 tiết có trong lịch dạy của người này");
    }
}
