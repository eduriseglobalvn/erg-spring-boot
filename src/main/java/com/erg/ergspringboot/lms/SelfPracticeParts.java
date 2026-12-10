package com.erg.ergspringboot.lms;

import java.util.List;

/**
 * "Tự ôn" parts of a self-practice quiz (BUG-035): at most {@link #MAX_PER_PART} questions a part, split evenly in the
 * published version's question order, earlier parts one longer when it does not divide (40 = 20+20, 61 = 21+20+20,
 * 35 = 18+17). The catalog and the grader both slice with this, so a part is always the same questions.
 */
public final class SelfPracticeParts {
    public static final int MAX_PER_PART = 30;

    private SelfPracticeParts() {
    }

    public static int count(int questions) {
        return questions <= 0 ? 0 : (questions + MAX_PER_PART - 1) / MAX_PER_PART;
    }

    /** The questions of {@code part} (1-based); empty when the part does not exist. */
    public static <T> List<T> slice(List<T> ordered, int part) {
        int parts = count(ordered.size());
        if (part < 1 || part > parts) return List.of();
        int base = ordered.size() / parts;
        int extra = ordered.size() % parts;
        int from = (part - 1) * base + Math.min(part - 1, extra);
        int to = from + base + (part <= extra ? 1 : 0);
        return List.copyOf(ordered.subList(from, to));
    }
}
