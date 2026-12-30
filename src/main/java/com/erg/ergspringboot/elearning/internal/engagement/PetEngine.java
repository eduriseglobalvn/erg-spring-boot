package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The student PET, pure (owner's rules 11/12/2026; eggs by the "Trứng PET" design board, 16/12/2026). An egg has an element and a
 * rarity and warms 1 degree a piece of work: an assignment's first hand-in or a self-study part's first run (PRACTICE), up
 * to {@link #need}; a MISSED changes nothing on the egg. Full, it hatches; then each hand-in grows the PET by its score x 2 EXP
 * and self-study by 1 EXP a correct answer up to {@link #PRACTICE_EXP_PER_DAY} a day,
 * through six stages, each with an LP bonus on positive SUBMIT deltas. The streak counts assignment hand-in days (STREAK rows). A
 * MISSED makes the hatched PET sad (no bonus) until the next hand-in and costs {@link #HUNGER_PER_DAY} fullness. Fullness also drops
 * that much at the end of each day with open work ({@link #hunger}); below {@link #HUNGRY_BELOW} there is no bonus, and after
 * {@link #SLEEP_AFTER_DAYS} such days at 0 the PET sleeps until the next hand-in (owner 24/12/2026: it no longer leaves).
 * Seeds come from on-time hand-ins and feed the PET,
 * without growth. Answers an egg cannot take pour on into the bought eggs, then into a small bank ({@link #fill}).
 */
final class PetEngine {

    /**
     * Degrees an egg needs, by rarity (owner 26/12/2026: +1 a piece of work, no longer +1 a correct answer):
     * C Thường, B Hiếm, A Sử thi, S Huyền thoại.
     * Lowered on 30/12/2026 from 30, 45, 60 and 100: at up to 4 degrees a day a legendary took 25 days.
     */
    private static final Map<String, Integer> NEED = Map.of("C", 20, "B", 30, "A", 40, "S", 60);
    /** The first egg has no rarity: it needs a common egg's degrees and ends in a free pick among {@link #STARTER}. */
    static final int STARTER_NEED = 20;
    /** Eggs a student holds at once, the current unhatched one included. */
    static final int EGG_SLOTS = 5;
    /** PETs on screen at once, the companion included (owner 30/12/2026). */
    static final int PETS_SHOWN = 2;
    /**
     * Pieces of work that warm an egg in one local day, so an egg cannot be hatched in one day of short quizzes. Self-study alone until
     * {@link #SHARED_CAP_START}, from then on self-study and assignments together (owner 27/12/2026, erg-system#539). The streak degree is
     * extra, and an EGG_SPEED event still multiplies each piece. From the same day on, work that earns 0 XP ({@link RankTopicXp#earnsNothing})
     * gives no degree and takes no place among the three; its seeds and EXP stay.
     */
    static final int WARM_WORK_PER_DAY = 3;
    static final Instant SHARED_CAP_START = LocalDate.of(2026, 12, 28).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /** Degrees kept while no egg can take them (owner 24/12/2026: none is lost); the next egg starts with them. */
    static final int BANK_MAX = 100;
    /** Owner 24/12/2026: stage 2 after 2-3 good hand-ins, stage 6 after about a term (was 200 / 600 / 1400 / 2800 / 5000). */
    static final List<Integer> STAGE_FROM = List.of(0, 50, 150, 400, 900, 1800);
    /** EXP self-study gives a hatched PET in one local day: half a perfect hand-in, so it helps but cannot replace assigned work. */
    static final int PRACTICE_EXP_PER_DAY = 10;
    static final List<Integer> STAGE_BONUS = List.of(3, 5, 8, 10, 12, 15);
    /** The 32 species of the 3D set (V232 maps the old 20), by tier like the FE's pet-model. */
    static final Map<String, List<String>> TIERS = Map.of(
            "C", List.of("cu", "meo", "tho", "shiba", "chuot", "heo", "gian", "canhcut"),
            "B", List.of("caotuyet", "gautrucdo", "soi", "huou", "trau", "ngua", "khi", "ga", "socbay"),
            "A", List.of("hotrang", "ronglua", "daibang", "sutu", "ran", "de", "camap"),
            "S", List.of("phuonghoang", "thanhlong", "cuuvi", "kylan", "bachho", "langbang", "huyenvu", "lacdieu"));
    static final Set<String> SPECIES = Set.copyOf(TIERS.values().stream().flatMap(List::stream).toList());
    /** Owner 30/12/2026: these hatch only from the Tết egg, sold on the Vietnam days {@link #TET_FROM} to {@link #TET_TO}, both included. */
    static final Map<String, List<String>> TET = Map.of("C", List.of("coc"), "B", List.of("cachep", "en"), "A", List.of("cong"), "S", List.of("nien"));
    static final Set<String> TET_SPECIES = Set.copyOf(TET.values().stream().flatMap(List::stream).toList());
    static final LocalDate TET_FROM = LocalDate.of(2027, 1, 18);
    static final LocalDate TET_TO = LocalDate.of(2027, 2, 14);
    /** The element of each species; an element and rarity without a species has no egg. */
    static final Map<String, String> ELEMENTS = Map.ofEntries(
            Map.entry("cu", "gio"), Map.entry("tho", "gio"), Map.entry("meo", "dat"), Map.entry("shiba", "lua"),
            Map.entry("soi", "gio"), Map.entry("huou", "dat"), Map.entry("gautrucdo", "lua"), Map.entry("caotuyet", "nuoc"),
            Map.entry("daibang", "gio"), Map.entry("ronglua", "lua"), Map.entry("sutu", "lua"), Map.entry("hotrang", "sam"),
            Map.entry("phuonghoang", "lua"), Map.entry("cuuvi", "lua"), Map.entry("thanhlong", "nuoc"), Map.entry("langbang", "nuoc"),
            Map.entry("bachho", "sam"), Map.entry("kylan", "anhsang"),
            Map.entry("chuot", "nuoc"), Map.entry("heo", "dat"), Map.entry("gian", "sam"), Map.entry("canhcut", "nuoc"),
            Map.entry("trau", "nuoc"), Map.entry("ngua", "gio"), Map.entry("khi", "dat"), Map.entry("ga", "lua"), Map.entry("socbay", "sam"),
            Map.entry("ran", "nuoc"), Map.entry("de", "dat"), Map.entry("camap", "nuoc"), Map.entry("huyenvu", "nuoc"), Map.entry("lacdieu", "gio"),
            Map.entry("coc", "dat"), Map.entry("cachep", "nuoc"), Map.entry("en", "gio"), Map.entry("cong", "gio"), Map.entry("nien", "dat"));
    /** BUG-097: the first pick is free among these; every later egg is drawn ({@link #hatch}). */
    static final Set<String> STARTER = Set.of("hotrang", "ronglua", "daibang", "sutu");
    /** Rarity odds of a random egg in hundredths of a percent, shown to the student: C 60 / B 28 / A 10 / S 2 (see {@link #odds}). */
    private static final int ODDS_C = 6000;
    private static final int ODDS_B = 2800;
    private static final int ODDS_A = 1000;
    private static final int ODDS_S = 200;
    /** The weekly egg is a B egg whose element changes each Monday, in this order; off sale since 30/12/2026, clients still read its element. */
    private static final List<String> WEEKLY = List.of("lua", "nuoc", "gio", "dat");
    private static final LocalDate WEEKLY_FROM = LocalDate.of(2026, 1, 5);
    static final Duration EARLY_WITHIN = Duration.ofHours(24);
    static final int FEED_FULLNESS = 25;
    static final int HUNGER_PER_DAY = 20;
    static final int HUNGRY_BELOW = 30;
    static final int SLEEP_AFTER_DAYS = 3;
    /** Fullness a sleeping PET wakes with. */
    static final int WAKE_FULLNESS = 50;
    /** A hand-in this many days after the last one brings a free random egg, at most {@link #COMEBACKS_PER_SEASON} times a season. */
    static final int COMEBACK_AFTER_DAYS = 7;
    static final int COMEBACKS_PER_SEASON = 2;

    /** species: drawn when the egg is added; null for a weekly egg and one stored before V255, which draw it when opened. */
    record Egg(String element, String rarity, String species) {
        Egg(String element, String rarity) {
            this(element, rarity, null);
        }
    }

    /** need: degrees the egg hatches at. streakDay: the local day of the last hand-in that counted for the streak. */
    record State(int warmth, int need, Instant hatchedAt, int growth, int seeds, boolean sad, int fullness, int streak, LocalDate streakDay) {
        boolean hatched() {
            return hatchedAt != null;
        }
    }

    /**
     * kind SUBMIT (score10, late, early, correct answers), PRACTICE (self-study, correct; its assignmentId is the attempt id), MISSED,
     * or STREAK (made by {@link #run}). warmth: the degrees it gives an egg, 1 with any correct answer, more in an EGG_SPEED event.
     */
    record Event(String assignmentId, String kind, Instant at, double score10, boolean late, boolean early, int correct, int warmth) {
        Event(String assignmentId, String kind, Instant at, double score10, boolean late, boolean early, int correct) {
            this(assignmentId, kind, at, score10, late, early, correct, Math.min(1, correct));
        }

        Event cold() {
            return new Event(assignmentId, kind, at, score10, late, early, correct, 0);
        }

        /** With the EGG_SPEED event running when the fact happened; rounded half up, so x1.5 gives 2 degrees. */
        Event sped(List<RankEngine.Boost> speed) {
            return new Event(assignmentId, kind, at, score10, late, early, correct, (int) Math.round(warmth * RankEngine.multiplier(speed, at)));
        }

        static Event missed(String assignmentId, Instant at) {
            return new Event(assignmentId, "MISSED", at, 0, false, false, 0);
        }

        static Event practice(String attemptId, Instant at, int correct) {
            return new Event(attemptId, "PRACTICE", at, 0, false, false, correct);
        }

        static Event submit(String assignmentId, Instant at, double score10, boolean late, boolean early, int correct) {
            return new Event(assignmentId, "SUBMIT", at, score10, late, early && !late, correct);
        }
    }

    /** streak: the streak length on a STREAK row, else 0. */
    record Row(Event event, int warmthDelta, int growthDelta, int seedsDelta, int bonusPct, int streak) { }

    record Result(State state, List<Row> rows) { }

    record Hunger(int fullness, int hungryDays) { }

    /** warmth: each egg's degrees after the pour. incubating: index of the first egg still not full, -1 when none. */
    record Fill(List<Integer> warmth, int incubating, int bank) { }

    private PetEngine() {
    }

    static State fresh() {
        return new State(0, STARTER_NEED, null, 0, 0, false, 100, 0, null);
    }

    /** {@code events} (all of the season's, written or not) with only the first {@link #WARM_WORK_PER_DAY} of each day still warming the egg. */
    static List<Event> capWarmth(List<Event> events) {
        Map<LocalDate, Integer> warmed = new HashMap<>();
        return events.stream().sorted(Comparator.comparing(Event::at).thenComparing(Event::assignmentId))
                .map(e -> e.warmth() > 0 && !e.at().isBefore(SHARED_CAP_START)
                        && warmed.merge(day(e.at()), 1, Integer::sum) > WARM_WORK_PER_DAY ? e.cold() : e)
                .toList();
    }

    /**
     * A self-study hand-in: part = quiz|part; noAnswers: no per-answer rows, so its correct count is the score fallback; wasted: it earns
     * 0 XP, so it does not warm the egg.
     */
    record PracticeRun(String attemptId, Instant at, String part, int correct, boolean noAnswers, boolean wasted) { }

    /**
     * One PRACTICE event per run. A retry adds only the correct answers beyond the best earlier run of the same part in the same
     * local week (Monday start, like the rank's weekly self-study reset), so repeating a part cannot be farmed.
     * The egg gets 1 degree for a part's first run of the week that is not wasted, at most {@link #WARM_WORK_PER_DAY} a local day.
     * shortcut: a run earlier than the season window is unseen, so a retry just after a season start may count in full.
     */
    static List<Event> practiceEvents(List<PracticeRun> runs, Set<String> zeroWritten) {
        Map<String, Integer> best = new HashMap<>();
        Set<String> warmParts = new HashSet<>();
        Map<LocalDate, Integer> warmed = new HashMap<>();
        List<Event> events = new ArrayList<>();
        List<PracticeRun> ordered = runs.stream()
                .sorted(Comparator.comparing(PracticeRun::at).thenComparing(PracticeRun::attemptId)).toList();
        for (PracticeRun r : ordered) {
            String key = r.part() + "|" + day(r.at()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            int before = best.getOrDefault(key, 0);
            best.put(key, Math.max(before, r.correct()));
            // A part's first run of the week counts whole; a retry only what beats it.
            if (r.correct() <= before) continue;
            int warmth = !r.wasted() && warmParts.add(key) && warmed.merge(day(r.at()), 1, Integer::sum) <= WARM_WORK_PER_DAY ? 1 : 0;
            // Only a run without answer rows can have been written as 0 by the old code; its top-up has its own key.
            String kind = r.noAnswers() && zeroWritten.contains(r.attemptId()) ? "PRACFIX" : "PRACTICE";
            events.add(new Event(r.attemptId(), kind, r.at(), 0, false, false, r.correct() - before, warmth));
        }
        return events;
    }

    /** Degrees an egg of {@code rarity} needs; null is the first egg. */
    static int need(String rarity) {
        return rarity == null ? STARTER_NEED : NEED.get(rarity);
    }

    /**
     * What a climbing egg shows (owner 30/12/2026): it starts common and, at the degrees a tier hatches at, hatches or climbs to the
     * next. The rarity it holds stays on the server, so no screen can tell it early.
     */
    static String shownRarity(String rarity, int warmth) {
        for (String tier : List.of("C", "B", "A")) if (tier.equals(rarity) || warmth < NEED.get(tier)) return tier;
        return "S";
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

    /** When the student comes back: the first new hand-in, if it is {@link #COMEBACK_AFTER_DAYS} or more after {@code last}; else null. */
    static Instant comeback(LocalDate last, List<Event> events) {
        Instant first = events.stream().filter(e -> "SUBMIT".equals(e.kind())).map(Event::at).min(Comparator.naturalOrder()).orElse(null);
        return last != null && first != null && ChronoUnit.DAYS.between(last, day(first)) >= COMEBACK_AFTER_DAYS ? first : null;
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
        return run(start, events, openDays, Map.of());
    }

    /** practiceExp: EXP self-study already gave, by local day, so the daily cap holds across calls. */
    static Result run(State start, List<Event> events, Set<LocalDate> openDays, Map<LocalDate, Integer> practiceExp) {
        Map<LocalDate, Integer> practised = new HashMap<>(practiceExp);
        List<Event> ordered = new ArrayList<>(events);
        ordered.sort(Comparator.comparing(Event::at).thenComparing(Event::assignmentId, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Event::kind));
        State state = start;
        List<Row> rows = new ArrayList<>();
        for (Event event : ordered) {
            LocalDate day = day(event.at());
            Row row = apply(state, event);
            if ("PRACTICE".equals(event.kind()) && state.hatched()) {
                int exp = Math.max(0, Math.min(event.correct(), PRACTICE_EXP_PER_DAY - practised.getOrDefault(day, 0)));
                practised.merge(day, exp, Integer::sum);
                row = new Row(event, 0, exp, 0, 0, 0);
            }
            rows.add(row);
            state = next(state, row);
            if (!"SUBMIT".equals(event.kind()) || state.streakDay() != null && !day.isAfter(state.streakDay())) continue;
            boolean kept = keepsStreak(state.streakDay(), day, openDays);
            state = new State(state.warmth(), state.need(), state.hatchedAt(), state.growth(), state.seeds(), state.sad(), state.fullness(),
                    kept ? state.streak() + 1 : 1, day);
            if (!kept) continue;
            // Owner 26/12/2026: a day that keeps the streak warms the egg 1 degree more.
            Event streak = new Event(null, "STREAK", event.at(), 0, false, false, 0, 1);
            Row streakRow = new Row(streak, warmth(state, streak), 0, 0, 0, state.streak());
            rows.add(streakRow);
            state = next(state, streakRow);
        }
        return new Result(state, rows);
    }

    private static State next(State state, Row row) {
        Event event = row.event();
        boolean missed = "MISSED".equals(event.kind());
        int warmth = state.warmth() + row.warmthDelta();
        Instant hatchedAt = state.hatched() ? state.hatchedAt() : warmth >= state.need() ? event.at() : null;
        boolean sad = state.hatched() && (missed || state.sad() && !"SUBMIT".equals(event.kind()));
        int fullness = !state.hatched() ? 100 : missed ? Math.max(0, state.fullness() - HUNGER_PER_DAY) : state.fullness();
        return new State(warmth, state.need(), hatchedAt, state.growth() + row.growthDelta(), state.seeds() + row.seedsDelta(), sad, fullness,
                state.streak(), state.streakDay());
    }

    /** A hand-in's EXP: its score out of 10, times 2 (0 to 20). */
    static int exp(double score10) {
        return (int) Math.round(Math.max(0, Math.min(10, score10)) * 2);
    }

    /** The degrees of {@code event} the companion's egg takes: none once hatched, never past its need. */
    private static int warmth(State state, Event event) {
        return state.hatched() ? 0 : Math.max(0, Math.min(event.warmth(), state.need() - state.warmth()));
    }

    /** One event's deltas; the bonus is the PET's before the event, so the hand-in that clears sadness gets none. */
    static Row apply(State state, Event event) {
        boolean submit = "SUBMIT".equals(event.kind());
        boolean good = submit && event.score10() >= 8;
        int seeds = submit && !event.late() ? 1 + (good ? 1 : 0) + (event.early() ? 1 : 0) : 0;
        int warmth = warmth(state, event);
        if (!submit) return new Row(event, warmth, 0, 0, 0, 0);
        if (!state.hatched()) return new Row(event, warmth, 0, seeds, 0, 0);
        return new Row(event, 0, exp(event.score10()), seeds, bonusPct(state), 0);
    }

    /**
     * Pours {@code degrees} into the bought eggs in the given order (the chosen one first, then oldest): each fills to its need and
     * the rest goes on to the next, so a full egg never swallows any; what no egg can take is banked up to {@link #BANK_MAX}.
     */
    static Fill fill(List<Integer> warmth, List<Integer> need, int degrees) {
        List<Integer> filled = new ArrayList<>();
        int incubating = -1;
        for (int i = 0; i < warmth.size(); i++) {
            int take = Math.max(0, Math.min(degrees, need.get(i) - warmth.get(i)));
            degrees -= take;
            filled.add(warmth.get(i) + take);
            if (incubating < 0 && filled.get(i) < need.get(i)) incubating = i;
        }
        return new Fill(filled, incubating, Math.min(BANK_MAX, degrees));
    }

    /** Rarity odds in hundredths of a percent, summing to 10000: an EGG_LEGEND event multiplies S and takes the added points from C. */
    static Map<String, Integer> odds(double legendMultiplier) {
        int legend = (int) Math.round(ODDS_S * legendMultiplier);
        return Map.of("C", ODDS_C + ODDS_S - legend, "B", ODDS_B, "A", ODDS_A, "S", legend);
    }

    static boolean tetOnSale(LocalDate day) {
        return !day.isBefore(TET_FROM) && !day.isAfter(TET_TO);
    }

    /** A rolled egg of {@code pool} ({@link #TIERS} or {@link #TET}): its rarity by {@link #odds}. */
    static Egg randomEgg(Map<String, List<String>> pool, double legendMultiplier, Map<String, Double> weights, Random random) {
        int roll = random.nextInt(10_000);
        for (Map.Entry<String, Integer> tier : odds(legendMultiplier).entrySet()) {
            roll -= tier.getValue();
            if (roll < 0) return egg(pool, tier.getKey(), weights, random);
        }
        throw new IllegalStateException("Odds must sum to 10000.");
    }

    /**
     * An egg of {@code pool} and {@code rarity} holding a species drawn from it, with its element;
     * {@code weights}: of the EGG_SPECIES events, 1 when absent.
     */
    static Egg egg(Map<String, List<String>> pool, String rarity, Map<String, Double> weights, Random random) {
        String species = draw(pool.get(rarity), weights, random);
        return new Egg(ELEMENTS.get(species), rarity, species);
    }

    /** The egg on sale in the Monday-to-Sunday week of {@code day}. */
    static Egg weeklyEgg(LocalDate day) {
        long week = Math.floorDiv(ChronoUnit.DAYS.between(WEEKLY_FROM, day), 7);
        return new Egg(WEEKLY.get(Math.floorMod(week, WEEKLY.size())), "B");
    }

    /** The species inside an egg: the one it was added with, else one among those of its element and rarity. */
    static String hatch(Egg egg, Random random) {
        if (egg.species() != null) return egg.species();
        return draw(TIERS.get(egg.rarity()).stream().filter(s -> ELEMENTS.get(s).equals(egg.element())).toList(), Map.of(), random);
    }

    private static String draw(List<String> species, Map<String, Double> weights, Random random) {
        double roll = random.nextDouble() * species.stream().mapToDouble(s -> weights.getOrDefault(s, 1.0)).sum();
        for (String s : species) {
            roll -= weights.getOrDefault(s, 1.0);
            if (roll < 0) return s;
        }
        return species.getLast();
    }
}
