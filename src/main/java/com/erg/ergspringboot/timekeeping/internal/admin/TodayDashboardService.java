package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.notifications.NotificationPushOptions;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.ActionItem;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.Bucket;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReminder;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RecentPunch;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.SiteCount;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayDashboard;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPeriodNote;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPersonStatus;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.day.DayAggregationService;
import com.erg.ergspringboot.timekeeping.internal.punch.PunchReminderJob;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchWindow;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLog;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLogRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkDayRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestStep;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestStepRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkShift;
import com.erg.ergspringboot.timekeeping.persistence.TkSite;
import com.erg.ergspringboot.timekeeping.persistence.TkSiteRepository;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.text.Collator;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A01 "Chấm công hôm nay" for one school or every configured school of the tenant. Everything is read in bulk
 * (roster, schools, punches, day rows, approved requests, current approval steps, one calendar read for the
 * not-punched roster). Not transactional on purpose: a calendar failure only blanks the "period soon" count.
 */
@Service
public class TodayDashboardService {

    private static final Logger log = LoggerFactory.getLogger(TodayDashboardService.class);
    private static final Duration PERIOD_SOON = Duration.ofMinutes(30);
    private static final Duration OVERDUE_ACTION = Duration.ofHours(24);
    private static final int RECENT = 20;
    private static final int REMIND_MAX = 200;
    private static final int REMIND_KEY_MAX = 64;
    private static final String REMINDER_TARGET = "PUNCH_REMINDER";

    private final UserRepository users;
    private final WorkContextResolver context;
    private final TkPunchRepository punches;
    private final TkDayRepository days;
    private final TkRequestRepository requests;
    private final TkRequestStepRepository steps;
    private final TkSiteRepository sites;
    private final CalendarReadPort calendar;
    private final NotificationAdminOperations notifications;
    private final AdminSupport support;
    private final TkAuditLogRepository audit;
    private final PunchReminders reminders;
    private final TransactionTemplate transaction;

    TodayDashboardService(UserRepository users, WorkContextResolver context, TkPunchRepository punches,
            TkDayRepository days, TkRequestRepository requests, TkRequestStepRepository steps,
            TkSiteRepository sites, CalendarReadPort calendar, NotificationAdminOperations notifications,
            AdminSupport support, TkAuditLogRepository audit,
            PunchReminders reminders, PlatformTransactionManager transactionManager) {
        this.users = users;
        this.context = context;
        this.punches = punches;
        this.days = days;
        this.requests = requests;
        this.steps = steps;
        this.sites = sites;
        this.calendar = calendar;
        this.notifications = notifications;
        this.support = support;
        this.audit = audit;
        this.reminders = reminders;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** {@code schoolId} null = every school with shifts or sites; {@code date} null = today in Vietnam. */
    public TodayDashboard today(String tenantId, String schoolId, LocalDate date) {
        return today(tenantId, SchoolScope.TENANT, schoolId, date);
    }

    /** A scoped caller sees only their managed schools: {@code schoolId} outside them is 403, omitted = all of theirs. */
    public TodayDashboard today(String tenantId, SchoolScope scope, String schoolId, LocalDate date) {
        LocalDate day = date == null ? support.today() : date;
        Instant now = support.clock().instant();

        String only = schoolId == null ? null : support.requireSchool(tenantId, scope, schoolId).getId();

        Map<String, String> schoolOf = context.schoolsOf(tenantId,
                users.findActiveUserIdsHoldingPermission(tenantId, AdminSupport.SELF, day), day);
        Set<String> schools;
        if (only != null) {
            schools = Set.of(only);
        } else {
            // under the company rule a person can be listed in a school with nothing configured of its own
            Set<String> listed = context.configuredSchools(tenantId);
            listed.addAll(schoolOf.values());
            schools = scope.restrict(listed);
        }
        Set<String> roster = schoolOf.entrySet().stream().filter(e -> schools.contains(e.getValue()))
                .map(Map.Entry::getKey).collect(Collectors.toCollection(LinkedHashSet::new));
        // the school filter runs in SQL: a one-school dashboard no longer loads the whole tenant's day
        List<TkPunch> dayPunches = schools.isEmpty() ? List.of()
                : punches.findByTenantIdAndSchoolIdInAndWorkDateOrderByServerTimeAscCodeAsc(tenantId, schools, day);
        List<TkPunch> counted = dayPunches.stream().filter(p -> p.getStatus() != PunchStatus.REJECTED).toList();
        Map<String, String> presentAt = new TreeMap<>(); // user -> school of the first counted IN
        counted.stream().filter(p -> p.getDirection() == PunchDirection.IN)
                .forEach(p -> presentAt.putIfAbsent(p.getUserId(), p.getSchoolId()));
        List<TkDay> late = (schools.isEmpty() ? List.<TkDay>of()
                : days.findByTenantIdAndSchoolIdInAndWorkDate(tenantId, schools, day)).stream()
                .filter(d -> d.getLateMinutes() > 0).toList();

        Map<RequestType, Set<String>> away = requests.findApprovedOn(tenantId, day).stream()
                .filter(r -> schools.contains(r.getSchoolId()) && r.getType() != RequestType.EXPLANATION)
                .collect(Collectors.groupingBy(TkRequest::getType, Collectors.mapping(TkRequest::getUserId,
                        Collectors.toSet())));
        Set<String> onLeave = away.getOrDefault(RequestType.LEAVE, Set.of());
        Set<String> onBusiness = away.getOrDefault(RequestType.BUSINESS, Set.of());
        // WFH people still punch (remotely), so only leave, business trips and a day without a shift excuse it
        Set<String> working = schoolsWithShift(tenantId, schools, day);
        Set<String> notPunched = roster.stream()
                .filter(u -> !presentAt.containsKey(u) && !onLeave.contains(u) && !onBusiness.contains(u)
                        && working.contains(schoolOf.get(u)))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        boolean isToday = day.equals(support.today());
        // lesson notes and buttons are about today only; a null read means the calendar failed
        Set<String> soon = isToday ? teachersStarting(tenantId, notPunched, now, now.plus(PERIOD_SOON)) : null;
        Set<String> laterToday = soon == null ? null : teachersStarting(tenantId, notPunched,
                day.atStartOfDay(WorkContextResolver.ZONE).toInstant(),
                day.plusDays(1).atStartOfDay(WorkContextResolver.ZONE).toInstant());
        Set<String> periodSoon = soon == null ? Set.of()
                : notPunched.stream().filter(soon::contains).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, TodayPeriodNote> notes = laterToday == null ? Map.of() : notPunched.stream().collect(
                Collectors.toMap(u -> u, u -> soon.contains(u) ? TodayPeriodNote.SOON
                        : laterToday.contains(u) ? TodayPeriodNote.TODAY : TodayPeriodNote.NONE));
        Set<String> remindable = isToday ? remindableSchools(tenantId,
                notPunched.stream().map(schoolOf::get).collect(Collectors.toSet()), day, now) : Set.of();
        Set<String> canRemind = notPunched.stream().filter(u -> remindable.contains(schoolOf.get(u)))
                .collect(Collectors.toSet());

        List<TkRequestStep> waiting = steps.findCurrentWaitingSteps(tenantId, schools);
        Set<String> pending = waiting.stream().map(TkRequestStep::getRequestId).collect(Collectors.toSet());
        Set<String> overdue = waiting.stream().filter(s -> s.getDueAt() != null && s.getDueAt().isBefore(now))
                .map(TkRequestStep::getRequestId).collect(Collectors.toSet());
        Set<String> overdueAction = waiting.stream()
                .filter(s -> s.getDueAt() != null && s.getDueAt().isBefore(now.minus(OVERDUE_ACTION)))
                .map(TkRequestStep::getRequestId).collect(Collectors.toCollection(LinkedHashSet::new));
        List<TkRequest> overdueRequests = overdueAction.isEmpty() ? List.of()
                : requests.findAllById(overdueAction).stream().filter(r -> tenantId.equals(r.getTenantId())).toList();
        List<TkPunch> toReview = dayPunches.stream()
                .filter(p -> p.getStatus() == PunchStatus.FLAGGED || p.getStatus() == PunchStatus.PENDING_REVIEW).toList();
        List<TkPunch> recent = dayPunches.stream().sorted(Comparator.comparing(TkPunch::getServerTime).reversed())
                .limit(RECENT).toList();

        Set<String> rosterAndPresentIds = new HashSet<>(roster);
        rosterAndPresentIds.addAll(presentAt.keySet());
        Set<String> nameIds = new HashSet<>(rosterAndPresentIds);
        nameIds.addAll(periodSoon);
        toReview.forEach(p -> nameIds.add(p.getUserId()));
        recent.forEach(p -> nameIds.add(p.getUserId()));
        overdueRequests.forEach(r -> nameIds.add(r.getUserId()));
        List<TkAuditLog> presses = remindersOn(tenantId, rosterAndPresentIds, day);
        presses.forEach(row -> {
            nameIds.add(row.getTargetId());
            nameIds.add(row.getActorId());
        });
        Map<String, String> names = support.names(tenantId, nameIds);
        Map<String, String> siteNames = sites.findByTenantIdOrderByNameAsc(tenantId).stream()
                .collect(Collectors.toMap(TkSite::getId, TkSite::getName, (a, b) -> a));

        List<ActionItem> actions = new ArrayList<>();
        periodSoon.forEach(u -> actions.add(new ActionItem("NOT_PUNCHED_PERIOD_SOON", u, u, names.get(u),
                "Chưa chấm công, có tiết trong 30 phút tới")));
        toReview.forEach(p -> actions.add(new ActionItem("PUNCH_REVIEW", p.getId(), p.getUserId(),
                names.get(p.getUserId()), p.getReason() == null ? "Lượt chấm cần duyệt" : p.getReason())));
        overdueRequests.forEach(r -> actions.add(new ActionItem("REQUEST_OVERDUE", r.getId(), r.getUserId(),
                names.get(r.getUserId()), "Đơn " + r.getCode() + " quá hạn duyệt hơn 24 giờ")));

        Map<String, String> schoolNames = support.schoolNames(tenantId, schools);
        Map<String, Long> lateBySchool = late.stream().collect(Collectors.groupingBy(TkDay::getSchoolId, Collectors.counting()));
        List<SiteCount> bySite = schools.stream().sorted().map(s -> new SiteCount(s, schoolNames.get(s),
                (int) roster.stream().filter(u -> s.equals(schoolOf.get(u))).count(),
                (int) presentAt.values().stream().filter(s::equals).count(),
                lateBySchool.getOrDefault(s, 0L).intValue())).toList();

        List<TodayPerson> dashboardPeople = people(rosterAndPresentIds, names, schoolOf, presentAt, onBusiness,
                onLeave, notPunched, counted, late, canRemind, notes);

        return new TodayDashboard(day, roster.size(), presentAt.size(), late.size(),
                late.stream().mapToInt(TkDay::getLateMinutes).sum(), notPunched.size(), periodSoon.size(),
                onLeave.size(), onBusiness.size(), pending.size(), overdue.size(), buckets(counted), actions,
                recent.stream().map(p -> recent(p, names.get(p.getUserId()), siteNames.get(p.getSiteId()))).toList(),
                bySite, dashboardPeople, reminders(presses, names, counted));
    }

    private static List<PunchReminder> reminders(List<TkAuditLog> presses, Map<String, String> names,
            List<TkPunch> counted) {
        Map<String, Instant> punchedIn = counted.stream().filter(p -> p.getDirection() == PunchDirection.IN)
                .collect(Collectors.toMap(TkPunch::getUserId, TkPunch::getServerTime, (first, later) -> first));
        return presses.stream().map(row -> new PunchReminder(row.getTargetId(), names.get(row.getTargetId()),
                row.getAt(), names.get(row.getActorId()), punchedIn.get(row.getTargetId()))).toList();
    }

    /** The dashboard's list: status group first, then full name in Vietnamese order. */
    private static List<TodayPerson> people(Set<String> ids, Map<String, String> names, Map<String, String> schoolOf,
            Map<String, String> presentAt, Set<String> onBusiness, Set<String> onLeave, Set<String> notPunched,
            List<TkPunch> counted, List<TkDay> late, Set<String> canRemind, Map<String, TodayPeriodNote> notes) {
        Map<String, List<TkPunch>> punchesOf = counted.stream().collect(Collectors.groupingBy(TkPunch::getUserId));
        Map<String, Integer> lateMinutes = late.stream().collect(Collectors.toMap(TkDay::getUserId,
                TkDay::getLateMinutes, Integer::sum));
        Collator collator = Collator.getInstance(Locale.forLanguageTag("vi"));
        return ids.stream().map(u -> {
            List<TkPunch> own = punchesOf.getOrDefault(u, List.of());
            return new TodayPerson(u, names.get(u), presentAt.getOrDefault(u, schoolOf.get(u)),
                    personStatus(u, presentAt, onBusiness, onLeave, notPunched),
                    DayAggregationService.firstIn(own).map(TkPunch::getServerTime).orElse(null),
                    DayAggregationService.latestOut(own).map(TkPunch::getServerTime).orElse(null),
                    lateMinutes.getOrDefault(u, 0), canRemind.contains(u), notes.get(u));
        }).sorted(Comparator.comparing(TodayPerson::status)
                .thenComparing(TodayPerson::name, Comparator.nullsLast(collator))
                .thenComparing(TodayPerson::userId)).toList();
    }

    private static TodayPersonStatus personStatus(String id, Map<String, String> presentAt, Set<String> onBusiness,
            Set<String> onLeave, Set<String> notPunched) {
        if (presentAt.containsKey(id)) return TodayPersonStatus.PRESENT;
        if (onBusiness.contains(id)) return TodayPersonStatus.BUSINESS;
        if (onLeave.contains(id)) return TodayPersonStatus.LEAVE;
        if (notPunched.contains(id)) return TodayPersonStatus.NOT_PUNCHED;
        return TodayPersonStatus.OFF;
    }

    /** "Nhắc chấm công" to tenant users without a counted IN today. Every press is its own send. */
    public RemindResult remind(String tenantId, String actorId, List<String> userIds) {
        return remind(tenantId, SchoolScope.TENANT, actorId, userIds, null);
    }

    /**
     * A scoped caller can only remind people whose school is in their scope; the others count as skipped.
     * {@code idempotencyKey} names one press, so its retry is not sent again; null makes this request its own press.
     */
    public RemindResult remind(String tenantId, SchoolScope scope, String actorId, List<String> userIds,
            String idempotencyKey) {
        if (userIds == null || userIds.isEmpty() || userIds.size() > REMIND_MAX) {
            throw AdminSupport.bad("INVALID_USERS", "Chọn từ 1 đến 200 nhân sự");
        }
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? UUID.randomUUID().toString() : idempotencyKey;
        if (key.length() > REMIND_KEY_MAX) {
            throw AdminSupport.bad("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key tối đa " + REMIND_KEY_MAX + " ký tự");
        }
        LocalDate day = support.today();
        Set<String> wanted = new LinkedHashSet<>(userIds);
        Set<String> known = users.findByTenantIdAndIdIn(tenantId, wanted).stream().map(User::getId)
                .collect(Collectors.toSet());
        Set<String> punchedIn = known.isEmpty() ? Set.of() : punches
                .findByTenantIdAndUserIdInAndWorkDateBetweenOrderByServerTimeAscCodeAsc(tenantId, known, day, day).stream()
                .filter(p -> p.getDirection() == PunchDirection.IN && p.getStatus() != PunchStatus.REJECTED)
                .map(TkPunch::getUserId).collect(Collectors.toSet());
        Map<String, String> schoolOf = context.schoolsOf(tenantId, known, day);
        // approved leave and business trips only: WFH people still punch, so they can be reminded
        Set<String> away = requests.findApprovedOn(tenantId, day).stream()
                .filter(r -> r.getType() == RequestType.LEAVE || r.getType() == RequestType.BUSINESS)
                .map(TkRequest::getUserId).collect(Collectors.toSet());
        Set<String> remindable = remindableSchools(tenantId, new HashSet<>(schoolOf.values()), day,
                support.clock().instant());
        Set<String> alreadySent = remindersOn(tenantId, known, day).stream()
                .filter(row -> key.equals(row.getDetail().get("key"))).map(TkAuditLog::getTargetId)
                .collect(Collectors.toSet());
        int sent = 0;
        for (String userId : wanted) {
            String school = schoolOf.get(userId);
            if (!known.contains(userId) || !scope.wide() && (school == null || !scope.allows(school))) continue;
            // the retry of a press that went out answers sent, whatever the person has done since
            if (alreadySent.contains(userId)) {
                sent++;
                continue;
            }
            if (punchedIn.contains(userId) || away.contains(userId) || !remindable.contains(school)) continue;
            try {
                // the reminder and its history row land together or not at all, so a retry can record both
                Boolean reminded = transaction.execute(status -> {
                    var response = notifications.send(tenantId, actorId, new AdminSendRequest(
                            "tk-remind:" + userId + ":" + day + ":" + key,
                            "TIMEKEEPING_PUNCH_REMINDER", "timekeeping_day", userId, "Nhắc chấm công",
                            "Bạn chưa chấm công vào hôm nay. Nhớ chấm công.", "/teacher/timekeeping/punch", "normal", "lms",
                            List.of(userId), null, push(tenantId, schoolOf.get(userId), day)));
                    // nobody receives it (inbox and push both off): not a reminder, so neither counted nor recorded
                    if (response.recipientCount() + response.outboxCount() == 0) return false;
                    support.audit(tenantId, actorId, "REMIND_PUNCH", REMINDER_TARGET, userId, Map.of("key", key));
                    return true;
                });
                if (Boolean.TRUE.equals(reminded)) sent++;
            } catch (RuntimeException ex) {
                log.warn("Punch reminder failed for user {}: {}", userId, ex.getClass().getSimpleName());
            }
        }
        return new RemindResult(sent, wanted.size() - sent);
    }

    /** Pushed like the automatic reminder: woken at once, and dropped when stale or when IN has closed. */
    private Map<String, String> push(String tenantId, String schoolId, LocalDate day) {
        Instant stale = support.clock().instant().plus(PunchReminderJob.LIFETIME);
        Instant closes = inCloses(tenantId, schoolId, day, context.shiftFor(tenantId, schoolId, day).orElseThrow());
        return Map.of(NotificationPushOptions.URGENCY, NotificationPushOptions.URGENCY_HIGH,
                NotificationPushOptions.OPEN, NotificationPushOptions.OPEN_ACTION,
                NotificationPushOptions.EXPIRES_AT, (closes.isBefore(stale) ? closes : stale).toString());
    }

    /** The admin presses of {@code day} (Vietnam time) on {@code userIds}, newest first. */
    private List<TkAuditLog> remindersOn(String tenantId, Set<String> userIds, LocalDate day) {
        if (userIds.isEmpty()) return List.of();
        return audit.findByTenantIdAndTargetTypeAndTargetIdInAndAtGreaterThanEqualAndAtLessThanOrderByAtDesc(tenantId,
                REMINDER_TARGET, userIds, day.atStartOfDay(WorkContextResolver.ZONE).toInstant(),
                day.plusDays(1).atStartOfDay(WorkContextResolver.ZONE).toInstant());
    }

    static RecentPunch recent(TkPunch p, String userName, String siteName) {
        return new RecentPunch(p.getId(), p.getCode(), p.getUserId(), userName, p.getSchoolId(), siteName,
                p.getServerTime(), p.getDirection(), p.getStatus(), Boolean.TRUE.equals(p.getRemote()),
                p.getPhotoKey() != null);
    }

    /** Schools of {@code schools} with a shift in effect on {@code day}. */
    private Set<String> schoolsWithShift(String tenantId, Set<String> schools, LocalDate day) {
        return schools.stream().filter(s -> context.shiftFor(tenantId, s, day).isPresent()).collect(Collectors.toSet());
    }

    /** Schools whose people can still punch in today: a shift, not locked, not a day off, IN not closed. */
    private Set<String> remindableSchools(String tenantId, Collection<String> schools, LocalDate day, Instant now) {
        return schools.stream().filter(school -> context.shiftFor(tenantId, school, day)
                .filter(shift -> !context.isLocked(tenantId, school, day)
                        && !reminders.dayOff(tenantId, school, day, shift)
                        && !now.isAfter(inCloses(tenantId, school, day, shift)))
                .isPresent()).collect(Collectors.toSet());
    }

    private Instant inCloses(String tenantId, String schoolId, LocalDate day, TkShift shift) {
        return PunchWindow.of(day, shift, context.policyFor(tenantId, schoolId, day))
                .inCloses().atZone(WorkContextResolver.ZONE).toInstant();
    }

    /** One calendar read: who of {@code userIds} has a published period starting in [from, to); null if it failed. */
    private Set<String> teachersStarting(String tenantId, Set<String> userIds, Instant from, Instant to) {
        if (userIds.isEmpty()) return Set.of();
        try {
            return calendar.teachersWithPeriodStarting(tenantId, userIds, from, to);
        } catch (RuntimeException ex) {
            log.warn("Period read failed for tenant {}: {}", tenantId, ex.getClass().getSimpleName());
            return null;
        }
    }

    /** 15-minute buckets (Vietnam time) holding at least one counted punch, in time order. */
    private static List<Bucket> buckets(List<TkPunch> counted) {
        Map<LocalTime, int[]> byStart = new TreeMap<>();
        for (TkPunch p : counted) {
            LocalTime t = p.getServerTime().atZone(WorkContextResolver.ZONE).toLocalTime();
            LocalTime start = LocalTime.of(t.getHour(), t.getMinute() / 15 * 15);
            int[] counts = byStart.computeIfAbsent(start, k -> new int[2]);
            counts[p.getDirection() == PunchDirection.IN ? 0 : 1]++;
        }
        return byStart.entrySet().stream().map(e -> new Bucket(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
    }
}
