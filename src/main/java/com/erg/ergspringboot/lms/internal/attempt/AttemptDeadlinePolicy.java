package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Attempt time rules: the assignment open window, the deadline frozen in the start policy snapshot (falling back
 * to the live assignment {@code dueAt}/duration for legacy attempts) and the server-side submit grace.
 */
final class AttemptDeadlinePolicy {
    private static final Logger log = LoggerFactory.getLogger(AttemptDeadlinePolicy.class);
    private final Duration submitGrace;

    AttemptDeadlinePolicy(Duration submitGrace) {
        this.submitGrace = submitGrace == null ? Duration.ZERO : submitGrace;
    }

    Duration submitGrace() {
        return submitGrace;
    }

    /** The earlier of the assignment due date and {@code startedAt + maxDurationMinutes}. */
    OffsetDateTime deadline(Assignment assignment, OffsetDateTime startedAt) {
        OffsetDateTime result = assignment.getDueAt();
        Integer minutes = assignment.getMaxDurationMinutes();
        if (minutes != null && minutes > 0 && startedAt != null) {
            OffsetDateTime durationDeadline = startedAt.plusMinutes(minutes);
            result = result == null || durationDeadline.isBefore(result) ? durationDeadline : result;
        }
        return result;
    }

    /**
     * The deadline in force now: the later of the start-snapshot deadline and the live assignment deadline. A teacher
     * giving more time (later dueAt, longer duration, no limit) lifts running attempts at once; less time only applies
     * to attempts started afterwards. An attempt started without any limit is never cut. Legacy attempts (no snapshot
     * deadline key) and corrupt snapshots use the live deadline.
     */
    OffsetDateTime effectiveDeadline(Attempt attempt, Assignment assignment) {
        OffsetDateTime live = deadline(assignment, attempt.getStartedAt());
        Map<String, Object> snapshot = map(attempt.getPolicySnapshot());
        if (!snapshot.containsKey("deadlineAt")) return live;
        Object frozen = snapshot.get("deadlineAt");
        if (frozen == null || frozen.toString().isBlank()) return null;
        OffsetDateTime started = snapshotDeadline(attempt);
        if (started == null) return live;
        if (live == null) return null;
        return live.isAfter(started) ? live : started;
    }

    boolean isExpired(Attempt attempt, Assignment assignment, OffsetDateTime now) {
        OffsetDateTime deadline = effectiveDeadline(attempt, assignment);
        return deadline != null && now.isAfter(deadline.plus(submitGrace));
    }

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter OPEN_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    void ensureOpen(Assignment a, OffsetDateTime now) { if (a.getStartAt() != null && now.isBefore(a.getStartAt())) throw new BadRequestException("Bài này chưa đến giờ mở. Mở lúc " + OPEN_TIME.format(a.getStartAt().atZoneSameInstant(VIETNAM)) + "."); if (a.getDueAt() != null && now.isAfter(a.getDueAt())) throw new BadRequestException("Bài này đã hết hạn nộp."); }

    boolean isPastDue(Assignment a, OffsetDateTime now) { return a.getDueAt() != null && now.isAfter(a.getDueAt()); }

    /** The deadline in force is the moment the teacher ended the assignment, not one the student missed. */
    boolean cutShort(Attempt attempt, Assignment assignment) {
        return Boolean.TRUE.equals(map(attempt.getPolicySnapshot()).get("endedByTeacher"))
                && Objects.equals(effectiveDeadline(attempt, assignment), snapshotDeadline(attempt));
    }

    /**
     * A submission after the deadline is still stored (never dropped); it is just flagged late. An attempt the teacher
     * cut short is collected right after its new deadline, so it gets the grace first.
     */
    boolean isLate(Attempt attempt, Assignment assignment, OffsetDateTime submitted) {
        OffsetDateTime deadline = effectiveDeadline(attempt, assignment);
        return deadline != null && submitted.isAfter(cutShort(attempt, assignment) ? deadline.plus(submitGrace) : deadline);
    }

    private OffsetDateTime snapshotDeadline(Attempt attempt) {
        Object value = map(attempt.getPolicySnapshot()).get("deadlineAt");
        if (value == null || value.toString().isBlank()) return null;
        try {
            return OffsetDateTime.parse(value.toString());
        } catch (RuntimeException invalid) {
            // P3-6: a corrupt snapshot is a server bug; make it visible and keep the bounded live deadline.
            log.warn("Attempt {} has an unparseable policy snapshot deadlineAt; using the assignment deadline", attempt.getId());
            return null;
        }
    }

    private <K,V> Map<K,V> map(Map<K,V> value) { return value == null ? Map.of() : value; }
}
