package com.erg.ergspringboot.lms;

import com.erg.ergspringboot.lms.persistence.Assignment;
import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * When a learner may see the score and the answer key of a "Kiểm tra" (BUG-098): only once the class's test window is
 * over, so students who finish early cannot pass answers on. Luyện tập results are never held back.
 */
public final class LmsResultRelease {
    /**
     * Covers the server submit grace ({@code erg.lms.attempt.submit-grace-seconds}, 90 s by default) so nobody still
     * handing in sees the key. shortcut: fixed, not read from that property; raise it if the grace is set above 90 s.
     */
    static final Duration HOLD_MARGIN = Duration.ofSeconds(90);

    private LmsResultRelease() { }

    /**
     * End of the class-wide test window plus the margin: {@code dueAt} when set, else {@code startAt + duration}.
     * Null for training, or when the test has no class-wide end (results are shown at once).
     */
    public static OffsetDateTime releaseAt(String kind, OffsetDateTime startAt, OffsetDateTime dueAt, Integer maxDurationMinutes) {
        if (!Assignment.KIND_TESTING.equals(Assignment.kindOf(kind))) return null;
        OffsetDateTime end = dueAt != null ? dueAt
                : startAt != null && maxDurationMinutes != null && maxDurationMinutes > 0 ? startAt.plusMinutes(maxDurationMinutes)
                : null;
        return end == null ? null : end.plus(HOLD_MARGIN);
    }

    public static OffsetDateTime releaseAt(Assignment assignment) {
        return assignment == null ? null : releaseAt(assignment.getKind(), assignment.getStartAt(), assignment.getDueAt(),
                assignment.getMaxDurationMinutes());
    }

    /** The release time while it is still ahead of {@code now} (results hidden), else null (results visible). */
    public static OffsetDateTime heldUntil(OffsetDateTime releaseAt, OffsetDateTime now) {
        return releaseAt != null && now.isBefore(releaseAt) ? releaseAt : null;
    }
}
