package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankTopicXp.Paid;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * XP of the student rank (owner's spec 07/12/2026), pure: the state is a fold of the counted assignments, each new batch in
 * time order. Each assignment counts once, on the first graded hand-in; a deadline without a hand-in by {@link #MISSED_AFTER}
 * is MISSED; a later hand-in of a training assignment is a REDO and earns when it beats the best score so far. Every hand-in keeps
 * the {@link Rules} of its day. The same ledger feeds the class/grade board. The stored column and API field are still named {@code lp}; they
 * hold XP.
 */
final class RankEngine {

    /** Low to high; ct has no divisions. */
    static final List<String> LADDER = List.of("go", "sat", "dong", "bac", "vang", "bk", "lb", "kc", "ct");
    static final String TOP = "ct";
    /** Hand-ins before this moment (00:00 01/09/2026, start of HK1, Vietnam time) do not count (owner, 08/12/2026: bù XP cả học kỳ). */
    static final Instant RANK_START = LocalDate.of(2026, 9, 1).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /**
     * The XP rules were announced on 07/12/2026: before then XP is only added (owner: "chỉ cộng"), so no MISSED deadline and no
     * LATE or RUSHED penalty counts before 00:00 07/12/2026.
     */
    static final Instant PENALTY_START = LocalDate.of(2026, 12, 7).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /** XP one division takes (Rank v2): higher tiers take longer; ct has no divisions and keeps adding up. */
    static final Map<String, Integer> DIVISION_XP =
            Map.of("go", 200, "sat", 300, "dong", 450, "bac", 700, "vang", 1000, "bk", 1500, "lb", 2200, "kc", 3000);
    /** Percent of the base XP a hand-in earns at each tier (owner, 16/12/2026): higher tiers earn more and need still more. */
    static final Map<String, Integer> TIER_PCT =
            Map.of("go", 100, "sat", 110, "dong", 120, "bac", 135, "vang", 150, "bk", 175, "lb", 185, "kc", 200, "ct", 200);
    /** The rules of 16/12/2026 count for hand-ins from here on (owner: "chỉ từ nay về sau"); V239 moved the XP bars to the new divisions. */
    static final Instant V2_START = LocalDate.of(2026, 12, 17).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /** From here on the first redo of a VN day earns even when it does not beat the best, like self-study (owner, 18/12/2026). */
    static final Instant REDO_DAILY_START = LocalDate.of(2026, 12, 18).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /**
     * Rank v3 (owner, 21/12/2026, issues #269-#271): a module (curriculum level) is worth {@link RankTopicXp#MODULE_XP}, split over its topics
     * by question count; work pays its topic's XP times the accuracy gained over its best before, plus the topic's XP once more at
     * the first 100%. No tier multiplier and no retry steps; a first hand-in keeps its speed and on-time bonus. XP before stays.
     */
    static final Instant V3_START = LocalDate.of(2026, 12, 22).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /**
     * Rank v4 (owner, 22/12/2026, issues #304-#305): the topic's XP is paid once more per assignment at the first 90%, never for
     * self-study (until {@link RankTopicXp#V5_START});
     * self-study pays up to the topic's XP a week, so what a full day cut off is still owed; a self-study that does not
     * beat the week's best is no series game; rushed is under 3 s per question and below 5/10. XP before stays.
     */
    static final Instant V4_START = LocalDate.of(2026, 12, 23).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    static final int TOO_FAST_SECONDS = 3; // from RankTopicXp.V6_START on rushed work earns nothing instead of losing XP
    static final double RUSHED_BELOW = 5;

    /** XP numbers of one rule set; {@code tiered}: the {@link #TIER_PCT} multiplier and the 80% / 70% retry steps. */
    record Rules(int accuracy, int speed, int onTime, int late, int rushed, int missed, boolean tiered) {
        static final Rules V1 = new Rules(50, 15, 10, -20, -10, -50, false);
        static final Rules V2 = new Rules(100, 30, 20, -40, -20, -100, true);

        static Rules at(Instant at) {
            return at.isBefore(V2_START) ? V1 : V2;
        }

        /** Percent of a first hand-in's XP that run number {@code run} of the same work earns. */
        int retryPct(int run) {
            return run <= 1 ? 100 : !tiered ? 90 : run == 2 ? 80 : 70;
        }

        int tierPct(String tier) {
            return tiered ? TIER_PCT.getOrDefault(tier, 100) : 100;
        }
    }
    static final int SHIELD_GAMES = 3;
    /** A deadline becomes MISSED this long after it passed (the sweep's period); a hand-in before that is only LATE. */
    static final Duration MISSED_AFTER = Duration.ofMinutes(15);

    /** The speed bonus needs at least this accuracy. */
    static final double SPEED_MIN_ACCURACY = 0.8;
    /** Without a time limit, a question is expected to take one minute. */
    static final Duration EXPECTED_PER_QUESTION = Duration.ofSeconds(60);

    /** The first tier whose division I ends in a promotion series; below it a full division I promotes at once (owner, 10/12/2026). */
    static final String SERIES_FROM = "bk";
    /** A series game is won with a score of at least this (out of 10). */
    static final double SERIES_WIN_SCORE = 8;
    /**
     * Owner, 22/12/2026 (#272): from 17/12 the first self-study of a Vietnam day is a series game too (a first hand-in of an
     * assignment always was), so a student without new work is not stuck at 0-0.
     */
    static final Instant PRACTICE_GAMES_START = LocalDate.of(2026, 12, 17).atStartOfDay(LeaderboardXp.ZONE).toInstant();

    /** {@code lp}: XP; {@code series}: in a promotion series with {@code seriesWins}/{@code seriesLosses} so far. */
    record State(String tier, Integer division, int lp, boolean series, int seriesWins, int seriesLosses, int shield) {
        static State of(String tier, Integer division, int lp) {
            return new State(tier, division, lp, false, 0, 0, 0);
        }

        int seriesGamesLeft(Instant at) {
            return series ? RankSeats.seriesGames(tier, at) - seriesWins - seriesLosses : 0;
        }
    }

    /**
     * kind SUBMIT, MISSED, REDO or PRACTICE. A SUBMIT or REDO carries its score (out of 10), accuracy (0-1), the time taken and
     * expected (null: unknown, no speed bonus), whether it was late or rushed, and the PET's {@code bonusPct}. {@code attemptId}:
     * the retry attempt of a REDO (an assignment can have several). {@code run}: 1 for the first time, 2 for the second, ...;
     * {@code better} false: a retry that does not beat the best, kept in the ledger at 0 XP so the student sees why. {@code correct}
     * of {@code total} questions, null when unknown.
     */
    record Event(String assignmentId, String kind, Instant at, double score10, double accuracy, Duration taken, Duration expected,
                 boolean late, boolean rushedTime, int bonusPct, String attemptId, int run, boolean better, Integer correct, Integer total,
                 int topicXp, double bestBefore) {
        static Event missed(String assignmentId, Instant at) {
            return new Event(assignmentId, "MISSED", at, 0, 0, null, null, false, false, 0, null, 0, true, null, null, 0, 0);
        }

        /**
         * A self-practice attempt (BUG-016): {@code id} is the attempt; {@code correct} of {@code total} questions right;
         * {@code run}: how many times the part was done, this one included.
         */
        static Event practice(String id, Instant at, int correct, int total, Duration taken, int run, boolean better) {
            double accuracy = total > 0 ? Math.min(1, Math.max(0, correct) / (double) total) : 0;
            return new Event(id, "PRACTICE", at, accuracy * 10, accuracy, taken, expectedTime(null, total), false, false, 0, null, run,
                    better, correct, total, 0, 0);
        }

        /** Accuracy from the score, no speed data. */
        static Event submit(String assignmentId, Instant at, double score10, boolean late, boolean rushedTime) {
            return submit(assignmentId, at, score10, score10 / 10, null, null, late, rushedTime);
        }

        static Event submit(String assignmentId, Instant at, double score10, double accuracy, Duration taken, Duration expected,
                            boolean late, boolean rushedTime) {
            return new Event(assignmentId, "SUBMIT", at, score10, accuracy, taken, expected, late, rushedTime, 0, null, 1, true, null, null,
                    0, 0);
        }

        Event withBonus(int pct) {
            return new Event(assignmentId, kind, at, score10, accuracy, taken, expected, late, rushedTime, pct, attemptId, run, better,
                    correct, total, topicXp, bestBefore);
        }

        Event withAnswers(int correct, int total) {
            return new Event(assignmentId, kind, at, score10, accuracy, taken, expected, late, rushedTime, bonusPct, attemptId, run, better,
                    correct, total, topicXp, bestBefore);
        }

        /** Rank v3: the XP the event's topic is worth and the best accuracy of the same work before it (0-1). */
        Event withTopic(int topicXp, double bestBefore) {
            return new Event(assignmentId, kind, at, score10, accuracy, taken, expected, late, rushedTime, bonusPct, attemptId, run, better,
                    correct, total, topicXp, bestBefore);
        }

        /** This hand-in as retry {@code attemptId}, the {@code run}-th of its assignment (no PET bonus). */
        Event asRetry(String attemptId, int run, boolean better) {
            return new Event(assignmentId, "REDO", at, score10, accuracy, taken, expected, late, rushedTime, 0, attemptId, run, better,
                    correct, total, topicXp, bestBefore);
        }
    }

    record Reason(String reason, int delta) { }

    /** {@code fromTier}: the tier the XP was earned at; {@code run}, {@code correct} and {@code total} as in the {@link Event}. */
    record Change(String assignmentId, String kind, Instant at, int delta, List<Reason> reasons, int lpAfter, String tier, Integer division,
                  String attemptId, String fromTier, int run, Integer correct, Integer total) { }

    /** kind PROMOTED or DEMOTED; {@code changeIndex}: the change that caused it (-1: the season reset). */
    record Move(String kind, String fromKey, Integer fromDivision, String toKey, Integer toDivision, Instant at, int changeIndex) { }

    /** {@code left}: placement games still to play after a rank reset (0: none); {@code wins} so far. */
    record Placement(int left, int wins) {
        static final Placement NONE = new Placement(0, 0);
    }

    /** An admin's rank event: positive XP in {@code [from, to)} is multiplied by {@code multiplier} (1: an announcement only). */
    record Boost(Instant from, Instant to, double multiplier) { }

    record Result(State state, List<Change> changes, List<Move> moves, Set<String> tiersReached, Placement placement) { }

    /**
     * A season is the school year, {@code [1 Sep, 1 Sep)} in Vietnam time (owner, 08/12/2026; the COURSE board), cut by the admin's
     * rank resets (BUG-100: one each học kỳ, 00:00 Vietnam time of the day): a season that starts at a reset is keyed by that day and
     * opens with {@link #PLACEMENT_GAMES} placement games ({@code placement}).
     */
    record Season(String key, String label, ZonedDateTime start, ZonedDateTime end, boolean placement, List<LocalDate> resets) {
        static Season at(Instant at) {
            return at(at, List.of());
        }

        static Season at(Instant at, List<LocalDate> resets) {
            LeaderboardXp.Window window = LeaderboardXp.window(LeaderboardXp.Period.COURSE, at.atZone(LeaderboardXp.ZONE));
            ZonedDateTime start = window.start();
            ZonedDateTime end = window.end();
            LocalDate reset = null;
            for (LocalDate day : resets) {
                ZonedDateTime from = day.atStartOfDay(LeaderboardXp.ZONE);
                if (from.toInstant().isAfter(at)) {
                    if (from.isBefore(end)) end = from;
                } else if (!from.isBefore(start)) {
                    start = from;
                    reset = day;
                }
            }
            int yearStart = window.start().getYear();
            if (reset == null) {
                return new Season(yearStart + "-" + (yearStart + 1), "Mùa " + yearStart + "–" + (yearStart + 1), start, end, false, resets);
            }
            return new Season(reset.toString(), "Mùa từ " + reset.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    start, end, true, resets);
        }

        Season previous() {
            return at(start.toInstant().minusSeconds(1), resets);
        }

        LocalDate startsOn() {
            return start.toLocalDate();
        }

        LocalDate endsOn() {
            return end.toLocalDate().minusDays(1);
        }

        /** The counted part of the season: from {@link #RANK_START} on. */
        ZonedDateTime countedFrom() {
            return start.toInstant().isBefore(RANK_START) ? RANK_START.atZone(LeaderboardXp.ZONE) : start;
        }
    }

    private RankEngine() {
    }

    /** Everyone starts at go IV with 0 XP. */
    static State fresh() {
        return State.of("go", 4, 0);
    }

    /** Soft reset into a new season: one tier down, division 4, 0 XP (go stays go 4); no previous season starts fresh. */
    static State seasonStart(State previous) {
        return seasonStart(previous, false);
    }

    /** {@code placement} (an admin reset): the same tier and division with 0 XP until the placement games settle it. */
    static State seasonStart(State previous, boolean placement) {
        if (previous == null || previous.tier() == null) return fresh();
        if (placement) return State.of(previous.tier(), previous.division(), 0);
        int index = LADDER.indexOf(previous.tier());
        return State.of(LADDER.get(Math.max(0, index - 1)), 4, 0);
    }

    /** max x accuracy. */
    static int accuracyXp(int max, double accuracy) {
        return (int) Math.round(max * Math.max(0, Math.min(1, accuracy)));
    }

    /** Up to {@code max} when accuracy is at least 80%: max x (1 - taken / expected); as slow as expected or slower gives 0. */
    static int speedXp(int max, double accuracy, Duration taken, Duration expected) {
        if (accuracy < SPEED_MIN_ACCURACY || taken == null || expected == null || expected.isZero() || taken.isNegative()) return 0;
        double ratio = (double) taken.toMillis() / expected.toMillis();
        return ratio >= 1 ? 0 : (int) Math.round(max * (1 - ratio));
    }

    /** The time limit, else {@link #EXPECTED_PER_QUESTION} per question; null when neither is known. */
    static Duration expectedTime(Integer maxDurationMinutes, Integer totalQuestions) {
        if (maxDurationMinutes != null && maxDurationMinutes > 0) return Duration.ofMinutes(maxDurationMinutes);
        if (totalQuestions != null && totalQuestions > 0) return EXPECTED_PER_QUESTION.multipliedBy(totalQuestions);
        return null;
    }

    /** Under 30% of the time limit, or without a limit under 15 s per question. */
    static boolean rushedTime(Instant startedAt, Instant submittedAt, Integer maxDurationMinutes, Integer totalQuestions) {
        if (startedAt == null || submittedAt == null) return false;
        long seconds = Duration.between(startedAt, submittedAt).toSeconds();
        if (maxDurationMinutes != null && maxDurationMinutes > 0) return seconds < maxDurationMinutes * 60L * 0.3;
        return totalQuestions != null && totalQuestions > 0 && seconds < totalQuestions * 15L;
    }

    /** Rank v4: too fast to have read the questions, whatever the time limit. */
    static boolean tooFast(Duration taken, Integer totalQuestions) {
        return taken != null && totalQuestions != null && totalQuestions > 0 && taken.toSeconds() < (long) totalQuestions * TOO_FAST_SECONDS;
    }

    /** Ordering position of a tier and division (higher is better). */
    static int position(String tier, Integer division) {
        if (tier == null) return -1;
        return LADDER.indexOf(tier) * 10 + (division == null ? 9 : 5 - division);
    }

    static Result run(State start, List<Event> events) {
        return run(start, Set.of(), Map.of(), events);
    }

    static Result run(State start, Set<String> missedBefore, List<Event> events) {
        return run(start, missedBefore, Map.of(), events);
    }

    /**
     * Folds new events (sorted here by time; those before {@link #RANK_START}, and MISSED before {@link #PENALTY_START}, are
     * dropped) from {@code start}; {@code missedBefore}: assignments already MISSED in the ledger; {@code practicedBefore}: the
     * self-practice XP already in the ledger per Vietnam day, for the daily cap.
     */
    static Result run(State start, Set<String> missedBefore, Map<LocalDate, Integer> practicedBefore, List<Event> events) {
        return run(start, Placement.NONE, List.of(), missedBefore, practicedBefore, events);
    }

    /**
     * {@code placement}: placement games left after a rank reset; while any are left nothing earns XP and every game (a first
     * hand-in or a missed deadline) is won or lost, the last one settles the tier (see {@link #placed}). {@code boosts}: the admin's
     * events.
     */
    static Result run(State start, Placement placement, List<Boost> boosts, Set<String> missedBefore,
            Map<LocalDate, Integer> practicedBefore, List<Event> events) {
        return run(start, placement, boosts, missedBefore, practicedBefore, events, PracticeGames.ON, Set.of());
    }

    /**
     * Whether the first self-study of a Vietnam day is a series game: OFF is the rule before #272 (to replay what was stored),
     * WINS_ONLY the make-up (a self-study under 8 is not held against the student afterwards), ON the rule from now on.
     * {@code practiceCounted}: self-studies the ledger already marks as a series game (SERIES_WIN / SERIES_LOSS): always a game.
     */
    enum PracticeGames { OFF, WINS_ONLY, ON }

    static Result run(State start, Placement placement, List<Boost> boosts, Set<String> missedBefore,
            Map<LocalDate, Integer> practicedBefore, List<Event> events, PracticeGames practiceGames, Set<String> practiceCounted) {
        return run(start, placement, boosts, missedBefore, practicedBefore, events, practiceGames, practiceCounted, Paid.NONE);
    }

    static Result run(State start, Placement placement, List<Boost> boosts, Set<String> missedBefore,
            Map<LocalDate, Integer> practicedBefore, List<Event> events, PracticeGames practiceGames, Set<String> practiceCounted,
            Paid paidBefore) {
        Paid paid = paidBefore.copy();
        List<Event> ordered = new ArrayList<>(events.stream().filter(e -> !e.at().isBefore(RANK_START)
                && !("MISSED".equals(e.kind()) && e.at().isBefore(PENALTY_START))).toList());
        ordered.sort((a, b) -> a.at().compareTo(b.at()) != 0 ? a.at().compareTo(b.at())
                : a.assignmentId().compareTo(b.assignmentId()) != 0 ? a.assignmentId().compareTo(b.assignmentId())
                : a.kind().compareTo(b.kind())); // MISSED before REDO before SUBMIT
        State state = start;
        List<Change> changes = new ArrayList<>();
        List<Move> moves = new ArrayList<>();
        Set<String> reached = new LinkedHashSet<>();
        reached.add(state.tier());
        Set<String> missed = new HashSet<>(missedBefore);
        Map<LocalDate, Integer> practiced = new HashMap<>(practicedBefore);
        // Days that already had a self-study row: the first one of a day is the series game (even one that earns nothing).
        Set<LocalDate> practiceDays = new HashSet<>(practicedBefore.keySet());
        for (Event event : ordered) {
            State before = state;
            List<Reason> reasons = new ArrayList<>();
            LocalDate day = event.at().atZone(LeaderboardXp.ZONE).toLocalDate();
            boolean v4 = !event.at().isBefore(V4_START);
            boolean practiceGame = "PRACTICE".equals(event.kind()) && !RankTopicGames.applies(event)
                    && (v4 ? event.better() && paid.gameDays().add(day) : practiceDays.add(day))
                    && (practiceCounted.contains(event.assignmentId()) || practiceGames != PracticeGames.OFF
                    && !event.at().isBefore(PRACTICE_GAMES_START) && (practiceGames == PracticeGames.ON || event.score10() >= SERIES_WIN_SCORE));
            // v4: a self-study at the week's best still earns what an earlier day's cap cut off.
            boolean owed = v4 && "PRACTICE".equals(event.kind()) && placement.left() == 0 && RankTopicXp.practiceOwed(event, paid) > 0;
            if (!event.better() && !owed) {
                reasons.add(new Reason("NOT_BETTER", 0));
                if (practiceGame && placement.left() == 0 && state.series()) {
                    boolean won = event.score10() >= SERIES_WIN_SCORE;
                    reasons.add(new Reason(won ? "SERIES_WIN" : "SERIES_LOSS", 0));
                    state = move(state, 0, true, won, event.at());
                }
            } else if (placement.left() > 0) {
                boolean wasMissed = missed.contains(event.assignmentId());
                if ("MISSED".equals(event.kind())) missed.add(event.assignmentId());
                boolean game = !"REDO".equals(event.kind()) && !"PRACTICE".equals(event.kind()) && !wasMissed;
                boolean won = "SUBMIT".equals(event.kind()) && event.accuracy() >= PLACEMENT_WIN_ACCURACY;
                reasons.add(new Reason(!game ? "PLACEMENT" : won ? "PLACEMENT_WIN" : "PLACEMENT_LOSS", 0));
                if (game) {
                    placement = new Placement(placement.left() - 1, placement.wins() + (won ? 1 : 0));
                    if (placement.left() == 0) {
                        state = placed(state, placement.wins());
                        reasons.add(new Reason("PLACEMENT_DONE", 0));
                    }
                }
            } else {
                state = apply(state, event, missed, practiced, multiplier(boosts, event.at()), reasons, practiceGame, paid);
            }
            int delta = reasons.stream().mapToInt(Reason::delta).sum();
            changes.add(new Change(event.assignmentId(), event.kind(), event.at(), delta, List.copyOf(reasons), state.lp(), state.tier(),
                    state.division(), event.attemptId(), before.tier(), event.run(), event.correct(), event.total()));
            reached.add(state.tier());
            if (position(before.tier(), before.division()) != position(state.tier(), state.division())) {
                boolean up = position(state.tier(), state.division()) > position(before.tier(), before.division());
                moves.add(new Move(up ? "PROMOTED" : "DEMOTED", before.tier(), before.division(), state.tier(), state.division(),
                        event.at(), changes.size() - 1));
            }
        }
        return new Result(state, changes, moves, reached, placement);
    }

    static final int PLACEMENT_GAMES = 5;
    /** A placement game is won with at least 80% of the answers right (owner, 14/12/2026). */
    static final double PLACEMENT_WIN_ACCURACY = 0.8;

    /** After the placement games (owner, 14/12/2026): 5 wins one tier up, 4 the same, 2-3 one tier down, 0-1 two tiers down. */
    static State placed(State base, int wins) {
        int shift = wins >= 5 ? 1 : wins == 4 ? 0 : wins >= 2 ? -1 : -2;
        if (shift == 0) return State.of(base.tier(), base.division(), 0);
        String tier = LADDER.get(Math.max(0, Math.min(LADDER.size() - 1, LADDER.indexOf(base.tier()) + shift)));
        return State.of(tier, TOP.equals(tier) ? null : 4, 0);
    }

    /** The biggest multiplier of the events running at {@code at}, else 1. */
    static double multiplier(List<Boost> boosts, Instant at) {
        return boosts.stream().filter(b -> !at.isBefore(b.from()) && at.isBefore(b.to())).mapToDouble(Boost::multiplier).max().orElse(1);
    }

    /** One event; appends its reasons (they sum to the XP delta). {@code multiplier}: of an admin event, its extra XP is EVENT_BONUS. */
    static State apply(State state, Event event, Set<String> missed, Map<LocalDate, Integer> practiced, double multiplier, List<Reason> reasons) {
        return apply(state, event, missed, practiced, multiplier, reasons, false, Paid.NONE.copy());
    }

    /** {@code practiceGame}: this self-study is the student's first of its Vietnam day, so a series game. */
    static State apply(State state, Event event, Set<String> missed, Map<LocalDate, Integer> practiced, double multiplier, List<Reason> reasons,
            boolean practiceGame, Paid paid) {
        boolean wasMissed = missed.contains(event.assignmentId());
        Rules rules = Rules.at(event.at());
        boolean v3 = !event.at().isBefore(V3_START);
        boolean v4 = !event.at().isBefore(V4_START);
        switch (event.kind()) {
            case "PRACTICE" -> {
                LocalDate day = event.at().atZone(LeaderboardXp.ZONE).toLocalDate();
                int left = Math.max(0, RankTopicXp.PRACTICE_DAILY_CAP - practiced.getOrDefault(day, 0));
                if (v4) {
                    RankTopicXp.addPractice(event, paid, reasons);
                } else if (v3) {
                    reasons.add(new Reason("PRACTICE", RankTopicXp.topicGain(event)));
                } else {
                    reasons.add(new Reason("PRACTICE", RankTopicXp.practiceXp(rules, event)));
                    addRetry(rules, event, reasons);
                    addTierBonus(rules, state, reasons);
                }
                int xp = sum(reasons);
                if (xp > left) reasons.add(new Reason("DAILY_CAP", left - xp));
                practiced.merge(day, Math.min(xp, left), Integer::sum);
                paid.paid().merge(paid.weekKey(event.assignmentId(), event.at()), Math.min(xp, left), Integer::sum);
            }
            case "MISSED" -> {
                missed.add(event.assignmentId());
                reasons.add(new Reason("MISSED", RankTopicXp.missedXp(rules, state.tier(), event.at())));
            }
            case "REDO" -> {
                if (v3) {
                    reasons.add(new Reason("ACCURACY", v4 ? RankTopicXp.topicShare(event) : RankTopicXp.topicGain(event)));
                    if (v4) RankTopicXp.addBonus(event, paid, reasons);
                } else {
                    handInReasons(rules, event, wasMissed, reasons);
                    addRetry(rules, event, reasons);
                    addTierBonus(rules, state, reasons);
                }
            }
            default -> {
                handInReasons(rules, event, wasMissed, reasons);
                if (v4) RankTopicXp.addBonus(event, paid, reasons);
                int gain = sum(reasons);
                int bonus = (int) Math.round(gain * event.bonusPct() / 100.0);
                if (gain > 0 && bonus > 0) reasons.add(new Reason("PET_BONUS", bonus));
                if (!v3) addTierBonus(rules, state, reasons);
            }
        }
        int gained = sum(reasons);
        int boost = (int) Math.round(gained * (multiplier - 1));
        if (gained > 0 && boost > 0) reasons.add(new Reason("EVENT_BONUS", boost));
        int delta = sum(reasons);
        // A series game: a first hand-in or a missed deadline, not a redo or a hand-in after its MISSED; from rank v7 a completed topic.
        Double topic = paid.game(event);
        boolean game = RankTopicGames.applies(event) ? topic != null : practiceGame || !wasMissed && !Set.of("REDO", "PRACTICE").contains(event.kind());
        boolean won = game && (topic != null ? topic : event.score10()) >= SERIES_WIN_SCORE;
        // Marks the game in the history (0 XP), so the student and the teacher see why the series moved.
        if (game && state.series()) reasons.add(new Reason(won ? "SERIES_WIN" : "SERIES_LOSS", 0));
        return move(state, delta, game, won, event.at());
    }

    private static int sum(List<Reason> reasons) {
        return reasons.stream().mapToInt(Reason::delta).sum();
    }

    /** The XP of a hand-in: accuracy, speed, on time, and the late and rushed penalties. */
    private static void handInReasons(Rules rules, Event event, boolean wasMissed, List<Reason> reasons) {
        boolean v3 = !event.at().isBefore(V3_START), v4 = !event.at().isBefore(V4_START);
        reasons.add(new Reason("ACCURACY", v4 ? RankTopicXp.topicShare(event)
                : v3 ? RankTopicXp.topicGain(event) : accuracyXp(rules.accuracy(), event.accuracy())));
        int speed = speedXp(rules.speed(), event.accuracy(), event.taken(), event.expected());
        if (speed > 0) reasons.add(new Reason("SPEED", speed));
        // After MISSED the assignment was already charged: no on-time bonus and no late or rushed penalty.
        if (!event.late() && !wasMissed && !RankTopicXp.earnsNothing(event)) reasons.add(new Reason("ON_TIME", rules.onTime()));
        boolean penalties = !wasMissed && !event.at().isBefore(PENALTY_START);
        if (penalties && event.late()) reasons.add(new Reason("LATE", rules.late()));
        boolean rushed = event.rushedTime() && event.score10() < (v4 ? RUSHED_BELOW : 8) && event.at().isBefore(RankTopicXp.V6_START);
        if (penalties && rushed) reasons.add(new Reason("RUSHED", rules.rushed()));
    }

    /** Takes a retry down to its share of the hand-in, never below 0. */
    private static void addRetry(Rules rules, Event event, List<Reason> reasons) {
        if (event.run() <= 1) return;
        int full = sum(reasons);
        reasons.add(new Reason("REDO", RankTopicXp.retryXp(rules, full, event.run()) - full));
    }

    /** The tier multiplier works on what was gained only: penalties are the same at every tier. */
    private static void addTierBonus(Rules rules, State state, List<Reason> reasons) {
        boolean retried = reasons.stream().anyMatch(r -> "REDO".equals(r.reason()));
        int gained = retried ? sum(reasons) : reasons.stream().mapToInt(r -> Math.max(0, r.delta())).sum();
        int bonus = (int) Math.round(gained * (rules.tierPct(state.tier()) - 100) / 100.0);
        if (bonus > 0) reasons.add(new Reason("TIER_BONUS", bonus));
    }

    /**
     * What a REDO earns when it counts, never below 0: the 1/12 redo make-up (owner 18/12/2026).
     * shortcut: the tier bonus is the student's tier now and the event boost is left out; exact replay if a student disputes it.
     */
    static int redoXp(State state, Event event, boolean wasMissed) {
        List<Reason> reasons = new ArrayList<>();
        if (!event.at().isBefore(V3_START)) return RankTopicXp.topicGain(event);
        Rules rules = Rules.at(event.at());
        handInReasons(rules, event, wasMissed, reasons);
        addRetry(rules, event, reasons);
        addTierBonus(rules, state, reasons);
        return Math.max(0, sum(reasons));
    }

    static State move(State state, int delta, boolean game, boolean won, Instant at) {
        String tier = state.tier();
        Integer division = state.division();
        int shield = Math.max(0, state.shield() - 1);
        if (state.series()) {
            // XP is capped at a full division in a series and nobody drops out of it before it ends.
            int lp = Math.max(0, Math.min(divisionXp(tier), state.lp() + delta));
            if (!game) return new State(tier, division, lp, true, state.seriesWins(), state.seriesLosses(), shield);
            int wins = state.seriesWins() + (won ? 1 : 0);
            int losses = state.seriesLosses() + (won ? 0 : 1);
            int games = RankSeats.seriesGames(tier, at);
            if (wins >= RankSeats.seriesWinsNeeded(games)) {
                String next = LADDER.get(LADDER.indexOf(tier) + 1);
                return new State(next, TOP.equals(next) ? null : 4, 0, false, 0, 0, SHIELD_GAMES);
            }
            if (losses > games - RankSeats.seriesWinsNeeded(games)) return new State(tier, division, divisionXp(tier) / 2, false, 0, 0, shield);
            return new State(tier, division, lp, true, wins, losses, shield);
        }
        int lp = state.lp() + delta;
        boolean shielded = state.shield() > 0;
        while (!TOP.equals(tier) && lp >= divisionXp(tier)) {
            if (division > 1) {
                lp -= divisionXp(tier);
                division--;
            } else if (LADDER.indexOf(tier) < LADDER.indexOf(SERIES_FROM)) {
                // Below Bạch kim there is no series: the next tier at once, keeping the XP left over, with the new-tier shield.
                lp -= divisionXp(tier);
                tier = LADDER.get(LADDER.indexOf(tier) + 1);
                division = 4;
                shield = SHIELD_GAMES;
            } else {
                // Division I full: the next tier needs a promotion series.
                return new State(tier, division, divisionXp(tier), true, 0, 0, shield);
            }
        }
        if (lp < 0) {
            boolean leavesTier = TOP.equals(tier) || division == 4;
            if (shielded && leavesTier || "go".equals(tier) && division == 4) {
                lp = 0;
            } else if (!TOP.equals(tier) && division < 4) {
                division++;
                lp = divisionXp(tier) * 3 / 4;
            } else {
                tier = LADDER.get(LADDER.indexOf(tier) - 1);
                division = 1;
                lp = divisionXp(tier) * 3 / 4;
            }
        }
        return new State(tier, division, lp, false, 0, 0, shield);
    }

    /** XP one division of {@code tier} takes; a demotion lands at three quarters of it, a failed series at half. */
    static int divisionXp(String tier) {
        return DIVISION_XP.getOrDefault(tier, 100);
    }

    static String reasonsText(List<Reason> reasons) {
        return reasons.stream().map(r -> r.reason() + ":" + r.delta()).collect(Collectors.joining(","));
    }

    static List<Reason> parseReasons(String text) {
        if (text == null || text.isBlank()) return List.of();
        List<Reason> reasons = new ArrayList<>();
        for (String part : text.split(",")) {
            int colon = part.indexOf(':');
            reasons.add(new Reason(part.substring(0, colon), Integer.parseInt(part.substring(colon + 1))));
        }
        return reasons;
    }
}
