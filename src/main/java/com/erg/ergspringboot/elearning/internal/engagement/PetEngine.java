package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The student PET, pure (owner's rules 11/12/2026, egg units BUG-096 14/12/2026). The egg fills in units: an assignment's first
 * hand-in scoring above {@link #GOOD_ABOVE} +1, each Vietnam day with any hand-in (assignment or self-study, a DAY row)
 * +{@link #UNITS_PER_NAC}, and each streak length that is a multiple of 3 another +{@link #UNITS_PER_NAC}; a MISSED changes nothing
 * on the egg. At {@link #HATCH_UNITS} units it hatches; then each hand-in grows the PET by its score x 2 EXP through six stages,
 * each with an LP bonus on positive SUBMIT deltas. The streak counts assignment hand-in days (STREAK rows). A MISSED makes the hatched
 * PET sad (no bonus) until the next hand-in and costs {@link #HUNGER_PER_DAY} fullness. Fullness also drops that much at the end of
 * each day with open work ({@link #hunger}); below {@link #HUNGRY_BELOW} there is no bonus, and after {@link #LEAVE_AFTER_DAYS}
 * such days at 0 the PET leaves (StudentPetService). Seeds come from on-time hand-ins and feed the PET, without growth.
 */
final class PetEngine {

    /** Units of a common egg's bar; rarer eggs get longer bars once the egg shop exists. */
    static final int HATCH_UNITS = 50;
    /** One step ("nấc") of the bar: a day with a hand-in, or a streak reaching a multiple of 3. */
    static final int UNITS_PER_NAC = 5;
    /** A hand-in fills a step only above this score out of 10 ("trên 80%"). */
    static final double GOOD_ABOVE = 8;
    static final List<Integer> STAGE_FROM = List.of(0, 200, 600, 1400, 2800, 5000);
    static final List<Integer> STAGE_BONUS = List.of(3, 5, 8, 10, 12, 15);
    /** The 18 species of the 3D set (V232 maps the old 20), by tier like the FE's pet-model. */
    static final Map<String, List<String>> TIERS = Map.of(
            "C", List.of("cu", "meo", "tho", "shiba"),
            "B", List.of("caotuyet", "gautrucdo", "soi", "huou"),
            "A", List.of("hotrang", "ronglua", "daibang", "sutu"),
            "S", List.of("phuonghoang", "thanhlong", "cuuvi", "kylan", "bachho", "langbang"));
    static final Set<String> SPECIES = Set.copyOf(TIERS.values().stream().flatMap(List::stream).toList());
    /** BUG-097: the first pick is free among these; every later egg is drawn ({@link #draw}). */
    static final Set<String> STARTER = Set.of("hotrang", "ronglua", "daibang", "sutu");
    /** Draw weights in percent, C 55 / B 30 / A 12 / S 3. */
    private static final List<Map.Entry<String, Integer>> DRAW = List.of(Map.entry("C", 55), Map.entry("B", 30), Map.entry("A", 12),
            Map.entry("S", 3));
    static final Duration EARLY_WITHIN = Duration.ofHours(24);
    static final int FEED_FULLNESS = 25;
    static final int HUNGER_PER_DAY = 20;
    static final int HUNGRY_BELOW = 30;
    static final int LEAVE_AFTER_DAYS = 3;

    /** streakDay: the local day of the last hand-in that counted for the streak. */
    record State(int warmth, Instant hatchedAt, int growth, int seeds, boolean sad, int fullness, int streak, LocalDate streakDay) {
        boolean hatched() {
            return hatchedAt != null;
        }
    }

    /** kind SUBMIT (score10, late, early), MISSED, DAY (the day's first hand-in of any kind, no assignment), or STREAK (made by {@link #run}). */
    record Event(String assignmentId, String kind, Instant at, double score10, boolean late, boolean early) {
        static Event day(Instant firstHandIn) {
            return new Event(null, "DAY", firstHandIn, 0, false, false);
        }

        static Event missed(String assignmentId, Instant at) {
            return new Event(assignmentId, "MISSED", at, 0, false, false);
        }

        static Event submit(String assignmentId, Instant at, double score10, boolean late, boolean early) {
            return new Event(assignmentId, "SUBMIT", at, score10, late, early && !late);
        }
    }

    /** streak: the streak length on a STREAK row, else 0. */
    record Row(Event event, int warmthDelta, int growthDelta, int seedsDelta, int bonusPct, int streak) { }

    record Result(State state, List<Row> rows) { }

    record Hunger(int fullness, int hungryDays) { }

    private PetEngine() {
    }

    static State fresh() {
        return new State(0, null, 0, 0, false, 100, 0, null);
    }

    /** 1 to 6. */
    static int stage(int growth) {
        int stage = 1;
        for (int i = 1; i < STAGE_FROM.size(); i++) if (growth >= STAGE_FROM.get(i)) stage = i + 1;
        return stage;
    }

    /** The LP bonus the PET gives now: none before the hatch, while sad or while hungry. */
    static int bonusPct(State state) {
        return state.hatched() && !state.sad() && state.fullness() >= HUNGRY_BELOW ? STAGE_BONUS.get(stage(state.growth()) - 1) : 0;
    }

    static LocalDate day(Instant at) {
        return at.atZone(LeaderboardXp.ZONE).toLocalDate();
    }

    /** A hand-in on {@code day} keeps the streak of {@code last} when every day between had no open work. */
    static boolean keepsStreak(LocalDate last, LocalDate day, Set<LocalDate> openDays) {
        if (last == null || !day.isAfter(last)) return false;
        for (LocalDate d = last.plusDays(1); d.isBefore(day); d = d.plusDays(1)) if (openDays.contains(d)) return false;
        return true;
    }

    /** Settles {@code openDays} ended days with open work: -{@link #HUNGER_PER_DAY} each, counting those that end at 0. */
    static Hunger hunger(int fullness, int hungryDays, long openDays) {
        for (long i = 0; i < openDays; i++) {
            fullness = Math.max(0, fullness - HUNGER_PER_DAY);
            hungryDays = fullness == 0 ? hungryDays + 1 : 0;
        }
        return new Hunger(fullness, hungryDays);
    }

    /**
     * Folds new events in time order (MISSED before SUBMIT on ties, like {@link RankEngine}). The first hand-in of a day after the
     * streak day adds a STREAK row when no day between had open work ({@code openDays}, local days), else restarts the streak at 1.
     */
    static Result run(State start, List<Event> events, Set<LocalDate> openDays) {
        List<Event> ordered = new ArrayList<>(events);
        ordered.sort(Comparator.comparing(Event::at).thenComparing(Event::assignmentId, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Event::kind));
        State state = start;
        List<Row> rows = new ArrayList<>();
        for (Event event : ordered) {
            // A day only fills an egg: after the hatch it leaves no row.
            if ("DAY".equals(event.kind()) && state.hatched()) continue;
            Row row = apply(state, event);
            rows.add(row);
            state = next(state, row);
            LocalDate day = day(event.at());
            if (!"SUBMIT".equals(event.kind()) || state.streakDay() != null && !day.isAfter(state.streakDay())) continue;
            boolean kept = keepsStreak(state.streakDay(), day, openDays);
            state = new State(state.warmth(), state.hatchedAt(), state.growth(), state.seeds(), state.sad(), state.fullness(),
                    kept ? state.streak() + 1 : 1, day);
            if (!kept) continue;
            Event streak = new Event(null, "STREAK", event.at(), 0, false, false);
            Row streakRow = new Row(streak, state.streak() % 2 == 0 ? eggUnits(state, UNITS_PER_NAC) : 0, 0, 0, 0, state.streak());
            rows.add(streakRow);
            state = next(state, streakRow);
        }
        return new Result(state, rows);
    }

    private static State next(State state, Row row) {
        Event event = row.event();
        boolean missed = "MISSED".equals(event.kind());
        int warmth = state.warmth() + row.warmthDelta();
        Instant hatchedAt = state.hatched() ? state.hatchedAt() : warmth >= HATCH_UNITS ? event.at() : null;
        boolean sad = state.hatched() && (missed || state.sad() && !"SUBMIT".equals(event.kind()));
        int fullness = !state.hatched() ? 100 : missed ? Math.max(0, state.fullness() - HUNGER_PER_DAY) : state.fullness();
        return new State(warmth, hatchedAt, state.growth() + row.growthDelta(), state.seeds() + row.seedsDelta(), sad, fullness,
                state.streak(), state.streakDay());
    }

    /** A hand-in's EXP: its score out of 10, times 2 (0 to 20). */
    static int exp(double score10) {
        return (int) Math.round(Math.max(0, Math.min(10, score10)) * 2);
    }

    /** One event's deltas; the bonus is the PET's before the event, so the hand-in that clears sadness gets none. */
    static Row apply(State state, Event event) {
        boolean submit = "SUBMIT".equals(event.kind());
        boolean good = submit && event.score10() >= 8;
        int seeds = submit && !event.late() ? 1 + (good ? 1 : 0) + (event.early() ? 1 : 0) : 0;
        if ("DAY".equals(event.kind())) return new Row(event, eggUnits(state, UNITS_PER_NAC), 0, 0, 0, 0);
        if (!submit) return new Row(event, 0, 0, 0, 0, 0);
        if (!state.hatched()) return new Row(event, event.score10() > GOOD_ABOVE ? eggUnits(state, 1) : 0, 0, seeds, 0, 0);
        return new Row(event, 0, exp(event.score10()), seeds, bonusPct(state), 0);
    }

    /** Units an unhatched egg gains, never past {@link #HATCH_UNITS}; none once hatched. */
    private static int eggUnits(State state, int units) {
        return state.hatched() ? 0 : Math.max(0, Math.min(units, HATCH_UNITS - state.warmth()));
    }

    /** BUG-097: a drawn species, C 55% / B 30% / A 12% / S 3%, uniform within the tier. */
    static String draw(Random random) {
        int roll = random.nextInt(100);
        for (Map.Entry<String, Integer> tier : DRAW) {
            roll -= tier.getValue();
            if (roll < 0) {
                List<String> species = TIERS.get(tier.getKey());
                return species.get(random.nextInt(species.size()));
            }
        }
        throw new IllegalStateException("Draw weights must sum to 100.");
    }
}
