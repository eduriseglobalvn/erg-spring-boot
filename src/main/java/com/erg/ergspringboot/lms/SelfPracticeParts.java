package com.erg.ergspringboot.lms;

import java.util.List;

/**
 * "Tự ôn" parts of a self-practice quiz (BUG-035): at most {@link #MAX_PER_PART} questions a part, split evenly in the
 * published version's question order, earlier parts one longer when it does not divide (40 = 20+20, 61 = 21+20+20,
 * 35 = 18+17). The catalog and the grader both slice with this, so a part is always the same questions.
 *
 * <p>A topic made from 04/01/2027 (erg-system#590) is "roomy": up to 50 questions is one part, up to 100 two, more is
 * three. Older topics keep the split above (owner, 02/01/2027), because a student's finished parts are stored by number.
 */
public final class SelfPracticeParts {
    public static final int MAX_PER_PART = 30;
    private static final int ROOMY_PER_PART = 50;
    private static final int ROOMY_MAX_PARTS = 3;

    /**
     * Whether quiz {@code q} (lms_quizzes) in topic {@code t} (curriculum_topics, may be missing) has roomy parts. Both must be
     * new: an old quiz moved into a new topic may already have finished parts.
     */
    public static final String ROOMY_SQL = "coalesce(least(q.created_at, t.created_at) >= timestamptz '2027-01-04 00:00+07'"
            + " and t.id is not null, false)";

    private SelfPracticeParts() {
    }

    public static int count(int questions, boolean roomy) {
        if (questions <= 0) return 0;
        return roomy ? Math.min(ROOMY_MAX_PARTS, (questions + ROOMY_PER_PART - 1) / ROOMY_PER_PART)
                : (questions + MAX_PER_PART - 1) / MAX_PER_PART;
    }

    /** The questions of {@code part} (1-based); empty when the part does not exist. */
    public static <T> List<T> slice(List<T> ordered, int part, boolean roomy) {
        int parts = count(ordered.size(), roomy);
        if (part < 1 || part > parts) return List.of();
        int base = ordered.size() / parts;
        int extra = ordered.size() % parts;
        int from = (part - 1) * base + Math.min(part - 1, extra);
        int to = from + base + (part <= extra ? 1 : 0);
        return List.copyOf(ordered.subList(from, to));
    }
}
