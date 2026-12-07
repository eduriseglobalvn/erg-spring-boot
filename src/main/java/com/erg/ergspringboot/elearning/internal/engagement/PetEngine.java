package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The student PET (owner's rules 03/12/2026), pure. Graded hand-ins warm the egg to {@link #HATCH} degrees; after the hatch they
 * grow the PET through six stages, each with an LP bonus on positive SUBMIT deltas. A MISSED cools the egg, or makes the hatched
 * PET sad (no bonus) until the next hand-in. Seeds come from on-time hand-ins and feed the PET. The PET never dies.
 * Warmth scale (owner 08/12/2026): the egg hatches at 30 degrees; V217 divided the old 0..100 warmth by 10, rounded up.
 */
final class PetEngine {

    static final int HATCH = 30;
    static final List<Integer> STAGE_FROM = List.of(0, 60, 180, 400, 750, 1200);
    static final List<Integer> STAGE_BONUS = List.of(3, 5, 8, 10, 12, 15);
    static final Set<String> SPECIES = Set.of("owl", "pig", "cat", "dog", "rabbit", "panda", "fox", "penguin", "hamster", "turtle",
            "koala", "tiger");
    static final Duration EARLY_WITHIN = Duration.ofHours(24);
    static final int FEED_FULLNESS = 25;
    static final int FEED_GROWTH = 2;
    static final int FULLNESS_DECAY_PER_DAY = 20;

    record State(int warmth, Instant hatchedAt, int growth, int seeds, boolean sad) {
        boolean hatched() {
            return hatchedAt != null;
        }
    }

    /** kind SUBMIT (score10, late, early) or MISSED. */
    record Event(String assignmentId, String kind, Instant at, double score10, boolean late, boolean early) {
        static Event missed(String assignmentId, Instant at) {
            return new Event(assignmentId, "MISSED", at, 0, false, false);
        }

        static Event submit(String assignmentId, Instant at, double score10, boolean late, boolean early) {
            return new Event(assignmentId, "SUBMIT", at, score10, late, early && !late);
        }
    }

    record Row(Event event, int warmthDelta, int growthDelta, int seedsDelta, int bonusPct) { }

    record Result(State state, List<Row> rows) { }

    private PetEngine() {
    }

    static State fresh() {
        return new State(0, null, 0, 0, false);
    }

    /** 1 to 6. */
    static int stage(int growth) {
        int stage = 1;
        for (int i = 1; i < STAGE_FROM.size(); i++) if (growth >= STAGE_FROM.get(i)) stage = i + 1;
        return stage;
    }

    /** The LP bonus the PET gives now: none before the hatch or while sad. */
    static int bonusPct(State state) {
        return state.hatched() && !state.sad() ? STAGE_BONUS.get(stage(state.growth()) - 1) : 0;
    }

    /** Fullness decays on read from the stored value at {@code fedAt}. */
    static int fullness(int stored, Instant fedAt, Instant now) {
        if (fedAt == null) return stored;
        long hours = Math.max(0, Duration.between(fedAt, now).toHours());
        return (int) Math.max(0, stored - hours * FULLNESS_DECAY_PER_DAY / 24);
    }

    /** Folds new events in time order (MISSED before SUBMIT on ties, like {@link RankEngine}). */
    static Result run(State start, List<Event> events) {
        List<Event> ordered = new ArrayList<>(events);
        ordered.sort((a, b) -> a.at().compareTo(b.at()) != 0 ? a.at().compareTo(b.at())
                : a.assignmentId().compareTo(b.assignmentId()) != 0 ? a.assignmentId().compareTo(b.assignmentId())
                : a.kind().compareTo(b.kind()));
        State state = start;
        List<Row> rows = new ArrayList<>();
        for (Event event : ordered) {
            Row row = apply(state, event);
            rows.add(row);
            int warmth = state.warmth() + row.warmthDelta();
            Instant hatchedAt = state.hatched() ? state.hatchedAt() : warmth >= HATCH ? event.at() : null;
            boolean sad = state.hatched() && ("MISSED".equals(event.kind()) || state.sad() && !"SUBMIT".equals(event.kind()));
            state = new State(warmth, hatchedAt, state.growth() + row.growthDelta(), state.seeds() + row.seedsDelta(), sad);
        }
        return new Result(state, rows);
    }

    /** One event's deltas; the bonus is the PET's before the event, so the hand-in that clears sadness gets none. */
    static Row apply(State state, Event event) {
        boolean submit = "SUBMIT".equals(event.kind());
        boolean good = submit && event.score10() >= 8;
        int seeds = submit && !event.late() ? 1 + (good ? 1 : 0) + (event.early() ? 1 : 0) : 0;
        int bonus = submit ? bonusPct(state) : 0;
        if (!state.hatched()) {
            if (!submit) return new Row(event, -Math.min(1, state.warmth()), 0, seeds, 0);
            // The old 0..20 points per hand-in on the new scale: divided by 10, rounded up (so 1 or 2 degrees, 0 for a late zero).
            int points = (event.late() ? 0 : 8) + (good ? 8 : (int) Math.round(event.score10() * 0.8)) + (event.early() ? 4 : 0);
            int warm = (points + 9) / 10;
            // The hatching hand-in only hatches: no growth.
            return new Row(event, Math.min(warm, HATCH - state.warmth()), 0, seeds, 0);
        }
        if (!submit) return new Row(event, 0, 0, 0, 0);
        int growth = (event.late() ? 0 : 6) + (good ? 8 : 0) + (event.early() ? 4 : 0);
        return new Row(event, 0, growth, seeds, bonus);
    }
}
