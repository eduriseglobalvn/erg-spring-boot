package com.erg.ergspringboot.lms;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.ReminderResponse;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.ReminderResult;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.Reminders;
import com.erg.ergspringboot.lms.LmsLiveProgressResponses.RetakeGrant;
import com.erg.ergspringboot.lms.internal.attempt.LiveMonitorActionStore;
import com.erg.ergspringboot.lms.internal.core.LmsAttemptService;
import com.erg.ergspringboot.lms.internal.core.LmsStudentService;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.AttemptRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teacher actions of the live progress page: remind students who have not handed in, and grant one more attempt on a
 * testing assignment. Same scope check as the page's reads ({@link LmsAssignmentAccessPolicy#readableAssignment}).
 */
@Service
@Transactional("postgresTransactionManager")
public class LmsLiveProgressActions {

    static final int MAX_REMINDERS = 200;

    private final AttemptRepository attempts;
    private final LmsAssignmentAccessPolicy policy;
    private final LmsStudentService students;
    private final LmsAttemptService attemptService;
    private final LiveMonitorActionStore store;
    private final LmsAssignmentReminderNotifier notifier;
    private final LmsReadCacheInvalidator caches;
    private final Clock clock;

    @Autowired
    public LmsLiveProgressActions(AttemptRepository attempts, LmsAssignmentAccessPolicy policy, LmsStudentService students,
                                  LmsAttemptService attemptService, LiveMonitorActionStore store,
                                  LmsAssignmentReminderNotifier notifier, LmsReadCacheInvalidator caches) {
        this(attempts, policy, students, attemptService, store, notifier, caches, Clock.systemUTC());
    }

    LmsLiveProgressActions(AttemptRepository attempts, LmsAssignmentAccessPolicy policy, LmsStudentService students,
                           LmsAttemptService attemptService, LiveMonitorActionStore store,
                           LmsAssignmentReminderNotifier notifier, LmsReadCacheInvalidator caches, Clock clock) {
        this.attempts = attempts;
        this.policy = policy;
        this.students = students;
        this.attemptService = attemptService;
        this.store = store;
        this.notifier = notifier;
        this.caches = caches;
        this.clock = clock;
    }

    /**
     * Sends "come back to your assignment" to each listed recipient who has not handed in, at most once per student
     * per 10 minutes (server-side). Others come back {@code skipped}; nobody outside the assignment is notified.
     */
    public ReminderResponse remind(String assignmentId, List<String> studentIds, UserAccessContext access) {
        String tenant = access.tenantId();
        Assignment assignment = policy.readableAssignment(tenant, assignmentId, access);
        Set<String> ids = new LinkedHashSet<>(studentIds == null ? List.of() : studentIds);
        ids.removeIf(id -> id == null || id.isBlank());
        if (ids.isEmpty()) throw new BadRequestException("studentIds is required");
        if (ids.size() > MAX_REMINDERS) throw new BadRequestException("at most " + MAX_REMINDERS + " students per reminder");
        Set<String> handedIn = new LinkedHashSet<>();
        for (Attempt attempt : attempts.findLatestHandedInByAssignment(tenant, assignmentId,
                LmsStatePolicy.completedAttemptStates())) {
            handedIn.add(attempt.getStudentId());
        }
        Map<String, Instant> last = store.reminders(tenant, assignmentId);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS); // what Postgres keeps, so the answer matches a later read
        String title = "Nhắc làm bài: " + label(assignment.getTitle());
        String body = "Thầy cô nhắc em quay lại hoàn thành bài này.";
        List<ReminderResult> results = new ArrayList<>(ids.size());
        for (String studentId : ids) {
            Student student = handedIn.contains(studentId) ? null : students.findByTenantIdAndId(tenant, studentId).orElse(null);
            String userId = student == null ? null : student.getAuthUserId();
            if (userId == null || userId.isBlank() || !policy.isRecipient(assignment, student, userId)) {
                results.add(new ReminderResult(studentId, "skipped", text(last.get(studentId))));
            } else if (!store.remind(tenant, assignmentId, studentId, access.userId(), now)) {
                results.add(new ReminderResult(studentId, "rate_limited", text(last.get(studentId))));
            } else {
                notifier.remind(tenant, access.userId(), "assignment-reminder:" + assignmentId + ":" + studentId + ":"
                        + now.toEpochMilli(), assignmentId, userId, title, body);
                results.add(new ReminderResult(studentId, "sent", text(now)));
            }
        }
        return new ReminderResponse(results);
    }

    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Reminders reminders(String assignmentId, UserAccessContext access) {
        policy.readableAssignment(access.tenantId(), assignmentId, access);
        Map<String, String> result = new LinkedHashMap<>();
        store.reminders(access.tenantId(), assignmentId).forEach((id, at) -> result.put(id, text(at)));
        return new Reminders(result);
    }

    /**
     * Gives one student one more attempt on a testing assignment whose attempt is used up. Appends an audit row (who,
     * when); the earlier attempt stays in the log and the new hand-in becomes the counted score.
     */
    public RetakeGrant grantRetake(String assignmentId, String studentId, UserAccessContext access) {
        String tenant = access.tenantId();
        Assignment assignment = policy.readableAssignment(tenant, assignmentId, access);
        if (!assignment.isTesting()) throw new BadRequestException("retakes are only granted on testing assignments");
        Student student = students.findByTenantIdAndId(tenant, studentId)
                .filter(found -> policy.isRecipient(assignment, found, found.getAuthUserId()))
                .orElseThrow(() -> new ResourceNotFoundException("student not found"));
        // A grant does not move the deadline: starting would still be refused, so say it before the teacher relies on it.
        if (assignment.getDueAt() != null && OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).isAfter(assignment.getDueAt())) {
            throw new BadRequestException("Bài đã hết hạn nộp. Hãy gia hạn bài trước, rồi cho học sinh làm lại.");
        }
        boolean running = attempts.findInProgressByAssignment(tenant, assignmentId).stream()
                .anyMatch(attempt -> student.getId().equals(attempt.getStudentId()));
        if (running) throw new ConflictException("the student has an attempt in progress");
        Attempt latest = attempts.findLatestHandedInByAssignment(tenant, assignmentId, LmsStatePolicy.completedAttemptStates())
                .stream().filter(attempt -> student.getId().equals(attempt.getStudentId())).findFirst()
                .orElseThrow(() -> new ConflictException("the student has not handed in yet"));
        if (!attemptService.limitReached(tenant, assignmentId, latest.getQuizId(), student.getId(),
                assignment.effectiveAttemptLimit())) {
            throw new ConflictException("the student still has an attempt left");
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS); // what Postgres keeps, so the answer matches a later read
        store.grant(tenant, assignmentId, student.getId(), access.userId(), now);
        // The student's dashboard offers the new attempt at once.
        caches.evictAttemptAfterCommit(tenant, latest, assignment, student.getAuthUserId());
        return new RetakeGrant(assignmentId, student.getId(), access.userId(), text(now));
    }

    private static String label(String title) {
        return title == null || title.isBlank() ? "bài tập" : title.trim();
    }

    private static String text(Instant value) {
        return value == null ? null : value.toString();
    }
}
