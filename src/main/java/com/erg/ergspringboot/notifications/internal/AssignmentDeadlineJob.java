package com.erg.ergspringboot.notifications.internal;

import com.erg.ergspringboot.lms.LmsNotificationProjection;
import com.erg.ergspringboot.lms.LmsNotificationProjection.DueAssignment;
import com.erg.ergspringboot.lms.LmsNotificationProjection.HandIn;
import com.erg.ergspringboot.notifications.persistence.NotificationMessageRepository;
import com.erg.ergspringboot.platform.events.ClusterJobLock;
import com.erg.ergspringboot.platform.security.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tells the assigning teacher, once per assignment, that the deadline passed with students still missing
 * ({@code ASSIGNMENT_DEADLINE_PASSED}). Assignments due 5 minutes to 24 hours ago are checked every 10 minutes;
 * one instance runs a pass (cluster lock) and the fixed dedupe key keeps reruns and restarts to one message.
 */
@Component
public class AssignmentDeadlineJob {

    static final String JOB_NAME = "notifications-assignment-deadline";
    /** Late hand-ins in the first minutes after the deadline still count before the teacher is told. */
    static final Duration GRACE = Duration.ofMinutes(5);
    /** shortcut: a downtime longer than this skips those deadlines; widen it if outages that long happen. */
    static final Duration LOOKBACK = Duration.ofHours(24);
    private static final Logger log = LoggerFactory.getLogger(AssignmentDeadlineJob.class);

    private final LmsNotificationProjection lms;
    private final LmsNotificationEventPublisher notifications;
    private final NotificationMessageRepository messages;
    private final ClusterJobLock jobLock;
    private final Clock clock;

    @Autowired
    public AssignmentDeadlineJob(LmsNotificationProjection lms, LmsNotificationEventPublisher notifications,
            NotificationMessageRepository messages, ObjectProvider<ClusterJobLock> jobLock) {
        this(lms, notifications, messages, jobLock.getIfAvailable(), Clock.systemUTC());
    }

    AssignmentDeadlineJob(LmsNotificationProjection lms, LmsNotificationEventPublisher notifications,
            NotificationMessageRepository messages, ClusterJobLock jobLock, Clock clock) {
        this.lms = lms;
        this.notifications = notifications;
        this.messages = messages;
        this.jobLock = jobLock;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${erg.notifications.assignment-deadline-delay:PT10M}", initialDelayString = "PT2M")
    public void run() {
        if (jobLock == null) {
            notifyPassedDeadlines();
        } else {
            jobLock.runExclusively(JOB_NAME, this::notifyPassedDeadlines);
        }
    }

    /** Returns how many teachers were notified in this pass. */
    int notifyPassedDeadlines() {
        OffsetDateTime to = OffsetDateTime.now(clock).minus(GRACE);
        List<DueAssignment> due;
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.maintenance())) {
            due = lms.openAssignmentsDueBetween(to.minus(LOOKBACK), to);
        }
        Map<String, List<DueAssignment>> byTenant = due.stream()
                .collect(Collectors.groupingBy(DueAssignment::tenantId, LinkedHashMap::new, Collectors.toList()));
        int sent = 0;
        for (var tenant : byTenant.entrySet()) {
            try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenant.getKey(), null, "system"))) {
                sent += notifyTenant(tenant.getKey(), tenant.getValue());
            } catch (RuntimeException ex) {
                log.warn("Assignment deadline notification failed for tenant {}: {}", tenant.getKey(),
                        ex.getClass().getSimpleName());
            }
        }
        return sent;
    }

    private int notifyTenant(String tenantId, List<DueAssignment> due) {
        // Skip what was already sent before counting, so a 24 h window does not recount every pass.
        Set<String> sent = new HashSet<>();
        messages.findByTenantIdAndDedupeKeyIn(tenantId, due.stream().map(a -> dedupeKey(a.assignmentId())).toList())
                .forEach(message -> sent.add(message.getDedupeKey()));
        List<DueAssignment> open = due.stream().filter(a -> !sent.contains(dedupeKey(a.assignmentId()))).toList();
        if (open.isEmpty()) return 0;
        Map<String, HandIn> handIns = lms.handIns(tenantId, open.stream().map(DueAssignment::assignmentId).toList());
        int count = 0;
        for (DueAssignment assignment : open) {
            HandIn handIn = handIns.get(assignment.assignmentId());
            if (handIn == null || handIn.missing() == 0) continue;
            try {
                notifications.assignmentDeadlinePassed(tenantId, assignment.assignmentId(), assignment.title(),
                        assignment.classId(), assignment.assignedBy(), handIn.missing(), handIn.total());
                count++;
            } catch (RuntimeException ex) {
                // One bad row (teacher account gone) must not block the rest of the tenant on every pass.
                log.warn("Assignment deadline notification failed for assignment {}: {}", assignment.assignmentId(),
                        ex.getClass().getSimpleName());
            }
        }
        return count;
    }

    static String dedupeKey(String assignmentId) {
        return "assignment-deadline:" + assignmentId;
    }
}
