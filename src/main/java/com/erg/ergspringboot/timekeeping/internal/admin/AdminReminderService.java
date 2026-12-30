package com.erg.ergspringboot.timekeeping.internal.admin;

import com.erg.ergspringboot.common.request.notifications.NotificationRequests.AdminSendRequest;
import com.erg.ergspringboot.notifications.NotificationAdminOperations;
import com.erg.ergspringboot.timekeeping.PunchDirection;
import com.erg.ergspringboot.timekeeping.PunchStatus;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.PunchReminder;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.RemindResult;
import com.erg.ergspringboot.timekeeping.TimekeepingAdminViews.TodayPerson;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchReminders;
import com.erg.ergspringboot.timekeeping.internal.schedule.PunchWindow;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLog;
import com.erg.ergspringboot.timekeeping.persistence.TkAuditLogRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPunch;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import com.erg.ergspringboot.timekeeping.persistence.TkRequestRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The admin's "Nhắc chấm công": who can still be reminded, the send, and the day's history. */
@Service
public class AdminReminderService {

    private static final Logger log = LoggerFactory.getLogger(AdminReminderService.class);
    private static final int REMIND_MAX = 200;
    private static final int REMIND_KEY_MAX = 64;
    private static final String REMINDER_TARGET = "PUNCH_REMINDER";

    private final UserRepository users;
    private final WorkContextResolver context;
    private final TkPunchRepository punches;
    private final TkRequestRepository requests;
    private final NotificationAdminOperations notifications;
    private final AdminSupport support;
    private final TkAuditLogRepository audit;
    private final PunchReminders reminders;
    private final TransactionTemplate transaction;

    AdminReminderService(UserRepository users, WorkContextResolver context, TkPunchRepository punches,
            TkRequestRepository requests, NotificationAdminOperations notifications, AdminSupport support,
            TkAuditLogRepository audit, PunchReminders reminders, PlatformTransactionManager transactionManager) {
        this.users = users;
        this.context = context;
        this.punches = punches;
        this.requests = requests;
        this.notifications = notifications;
        this.support = support;
        this.audit = audit;
        this.reminders = reminders;
        this.transaction = new TransactionTemplate(transactionManager);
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
        // only people who punch, as on the today board: nobody else can be told to
        Set<String> known = users.findActiveUserIdsHoldingPermission(tenantId, AdminSupport.SELF, day).stream()
                .filter(wanted::contains).collect(Collectors.toSet());
        Set<String> punchedIn = known.isEmpty() ? Set.of() : punches
                .findByTenantIdAndUserIdInAndWorkDateBetweenOrderByServerTimeAscCodeAsc(tenantId, known, day, day).stream()
                .filter(p -> p.getDirection() == PunchDirection.IN && p.getStatus() != PunchStatus.REJECTED)
                .map(TkPunch::getUserId).collect(Collectors.toSet());
        Map<String, String> schoolOf = context.schoolsOf(tenantId, known, day);
        // approved leave and business trips only: WFH people still punch, so they can be reminded
        Set<String> away = known.isEmpty() ? Set.of() : requests.findApprovedBetween(tenantId, known, day, day).stream()
                .filter(r -> r.getType() == RequestType.LEAVE || r.getType() == RequestType.BUSINESS)
                .map(TkRequest::getUserId).collect(Collectors.toSet());
        Map<String, Instant> closes = remindableSchools(tenantId, new HashSet<>(schoolOf.values()), day,
                support.clock().instant());
        Set<String> alreadySent = pressesOn(tenantId, known, day).stream()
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
            if (punchedIn.contains(userId) || away.contains(userId) || !closes.containsKey(school)) continue;
            try {
                // the reminder and its history row land together or not at all, so a retry can record both
                Boolean reminded = transaction.execute(status -> {
                    var response = notifications.send(tenantId, actorId, new AdminSendRequest(
                            "tk-remind:" + userId + ":" + day + ":" + key,
                            "TIMEKEEPING_PUNCH_REMINDER", "timekeeping_day", userId, "Nhắc chấm công",
                            "Bạn chưa chấm công vào hôm nay. Nhớ chấm công.", "/teacher/timekeeping/punch", "normal", "lms",
                            List.of(userId), null, push(closes.get(school))));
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

    /** Pushed like the automatic reminder, and also dropped when IN has closed. */
    private Map<String, String> push(Instant closes) {
        Instant stale = support.clock().instant().plus(PunchReminders.LIFETIME);
        return PunchReminders.push(closes.isBefore(stale) ? closes : stale);
    }

    /** The admin presses of {@code day} (Vietnam time) on {@code userIds}, newest first. */
    List<TkAuditLog> pressesOn(String tenantId, Set<String> userIds, LocalDate day) {
        if (userIds.isEmpty()) return List.of();
        return audit.findByTenantIdAndTargetTypeAndTargetIdInAndAtGreaterThanEqualAndAtLessThanOrderByAtDesc(tenantId,
                REMINDER_TARGET, userIds, WorkContextResolver.startOfDay(day),
                WorkContextResolver.startOfDay(day.plusDays(1)));
    }

    /** The dashboard's history rows; {@code people} holds everyone a press of the day can be about. */
    static List<PunchReminder> rows(List<TkAuditLog> presses, Map<String, String> names, List<TodayPerson> people) {
        Map<String, TodayPerson> byId = people.stream().collect(Collectors.toMap(TodayPerson::userId, p -> p));
        return presses.stream().map(row -> {
            TodayPerson person = byId.get(row.getTargetId());
            return new PunchReminder(row.getTargetId(), names.get(row.getTargetId()), row.getAt(),
                    names.get(row.getActorId()), person == null ? null : person.firstIn());
        }).toList();
    }

    /**
     * Schools whose people can still punch in today (a shift, IN not closed, not locked, not a day off), each with
     * the moment IN closes.
     */
    Map<String, Instant> remindableSchools(String tenantId, Collection<String> schools, LocalDate day, Instant now) {
        Map<String, Instant> open = new HashMap<>();
        for (String school : schools) {
            context.shiftFor(tenantId, school, day).ifPresent(shift -> {
                Instant closes = PunchWindow.of(day, shift, context.policyFor(tenantId, school, day))
                        .inCloses().atZone(WorkContextResolver.ZONE).toInstant();
                if (!now.isAfter(closes) && !context.isLocked(tenantId, school, day)
                        && !reminders.dayOff(tenantId, school, day, shift)) {
                    open.put(school, closes);
                }
            });
        }
        return open;
    }
}
