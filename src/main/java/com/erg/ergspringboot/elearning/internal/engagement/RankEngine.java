package com.erg.ergspringboot.elearning.internal.engagement;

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
 * is MISSED; a later hand-in of a training assignment that beats the best score so far is a REDO (owner, 10/12/2026: XP of a new
 * hand-in x 0.9). The same ledger feeds the class/grade board. The stored column and API field are still named {@code lp}; they
 * hold XP.
 */
final class RankEngine {

    /** Low to high; ct has no divisions. */
    static final List<String> LADDER = List.of("go", "sat", "dong", "bac", "vang", "bk", "kc", "ct");
    static final String TOP = "ct";
    /** Hand-ins before this moment (00:00 01/09/2026, start of HK1, Vietnam time) do not count (owner, 08/12/2026: bù XP cả học kỳ). */
    static final Instant RANK_START = LocalDate.of(2026, 9, 1).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /**
     * The XP rules were announced on 07/12/2026: before then XP is only added (owner: "chỉ cộng"), so no MISSED deadline and no
     * LATE or RUSHED penalty counts before 00:00 07/12/2026.
     */
    static final Instant PENALTY_START = LocalDate.of(2026, 12, 7).atStartOfDay(LeaderboardXp.ZONE).toInstant();
    /** XP one division takes (Rank v2): higher tiers take longer; ct has no divisions and keeps adding up. */
    static final Map<String, Integer> DIVISION_XP = Map.of("go", 100, "sat", 150, "dong", 200, "bac", 300, "vang", 400, "bk", 500, "kc", 600);
    static final int SHIELD_GAMES = 3;
    static final int CHALLENGER_SEATS = 10;
    /** A deadline becomes MISSED this long after it passed (the sweep's period); a hand-in before that is only LATE. */
    static final Duration MISSED_AFTER = Duration.ofMinutes(15);

    static final int ACCURACY_XP = 50;
    static final int SPEED_XP = 15;
    /** The speed bonus needs at least this accuracy. */
    static final double SPEED_MIN_ACCURACY = 0.8;
    /** Without a time limit, a question is expected to take one minute. */
    static final Duration EXPECTED_PER_QUESTION = Duration.ofSeconds(60);
    static final int ON_TIME = 10;
    /** A retry ("làm lại") earns this share of what the same hand-in would earn as the first one (owner, 10/12/2026). */
    static final double RETRY_RATE = 0.9;
    /**
     * BUG-105 went live at 20:45 14/12/2026 (Vietnam time). A redo before then keeps the old rule (90% of the whole hand-in): a rule
     * change does not reach back, so nobody loses a rank they already had (owner, 14/12/2026: "Giữ hạng cũ mùa này").
     */
    static Instant REDO_GAP_START = Instant.parse("2026-12-14T13:45:00Z"); // not final: tests whose redo is "3 hours ago" move it back

    static final int LATE = -20;
    static final int RUSHED = -10;
    static final int MISSED = -50;

    /** The first tier whose division I ends in a promotion series; below it a full division I promotes at once (owner, 10/12/2026). */
    static final String SERIES_FROM = "bk";
    static final int SERIES_GAMES = 3;
    static final int SERIES_WINS = 2;
    /** A series game is won with a score of at least this (out of 10). */
    static final double SERIES_WIN_SCORE = 8;

    /** {@code lp}: XP; {@code series}: in a promotion series with {@code seriesWins}/{@code seriesLosses} so far. */
    record State(String tier, Integer division, int lp, boolean series, int seriesWins, int seriesLosses, int shield) {
        static State of(String tier, Integer division, int lp) {
            return new State(tier, division, lp, false, 0, 0, 0);
        }

        int seriesGamesLeft() {
            return series ? SERIES_GAMES - seriesWins - seriesLosses : 0;
        }
    }

    /**
     * kind SUBMIT, MISSED, REDO or PRACTICE. A SUBMIT or REDO carries its score (out of 10), accuracy (0-1), the time taken and
     * expected (null: unknown, no speed bonus), whether it was late or rushed, and the PET's {@code bonusPct}. {@code attemptId}:
     * the retry attempt of a REDO (an assignment can have several). {@code retry}: a PRACTICE of a part done before.
     */
    record Event(String assignmentId, String kind, Instant at, double score10, double accuracy, Duration taken, Duration expected,
                 boolean late, boolean rushedTime, int bonusPct, String attemptId, boolean retry) {
        static Event missed(String assignmentId, Instant at) {
            return new Event(assignmentId, "MISSED", at, 0, 0, null, null, false, false, 0, null, false);
        }

        /**
         * A self-practice attempt (BUG-016): {@code id} is the attempt; {@code correct} of {@code total} questions right;
         * {@code retry}: the part was done before.
         */
        static Event practice(String id, Instant at, int correct, int total, Duration taken, boolean retry) {
            double accuracy = total > 0 ? Math.min(1, Math.max(0, correct) / (double) total) : 0;
            return new Event(id, "PRACTICE", at, accuracy * 10, accuracy, taken, expectedTime(null, total), false, false, 0, null, retry);
        }

        /** Accuracy from the score, no speed data. */
        static Event submit(String assignmentId, Instant at, double score10, boolean late, boolean rushedTime) {
            return submit(assignmentId, at, score10, score10 / 10, null, null, late, rushedTime);
        }

        static Event submit(String assignmentId, Instant at, double score10, double accuracy, Duration taken, Duration expected,
                            boolean late, boolean rushedTime) {
            return new Event(assignmentId, "SUBMIT", at, score10, accuracy, taken, expected, late, rushedTime, 0, null, false);
        }

        Event withBonus(int pct) {
            return new Event(assignmentId, kind, at, score10, accuracy, taken, expected, late, rushedTime, pct, attemptId, retry);
        }

        /** This hand-in as retry {@code attemptId} of its assignment (no PET bonus). */
        Event asRetry(String attemptId) {
            return new Event(assignmentId, "REDO", at, score10, accuracy, taken, expected, late, rushedTime, 0, attemptId, true);
        }
    }

    record Reason(String reason, int delta) { }

    record Change(String assignmentId, String kind, Instant at, int delta, List<Reason> reasons, int lpAfter, String tier, Integer division,
                  String attemptId) { }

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

    /** round(50 x accuracy). */
    static int accuracyXp(double accuracy) {
        return (int) Math.round(ACCURACY_XP * Math.max(0, Math.min(1, accuracy)));
    }

    /** Up to 15 when accuracy is at least 80%: 15 x (1 - taken / expected); as slow as expected or slower gives 0. */
    static int speedXp(double accuracy, Duration taken, Duration expected) {
        if (accuracy < SPEED_MIN_ACCURACY || taken == null || expected == null || expected.isZero() || taken.isNegative()) return 0;
        double ratio = (double) taken.toMillis() / expected.toMillis();
        return ratio >= 1 ? 0 : (int) Math.round(SPEED_XP * (1 - ratio));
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

    /** Ordering position of a tier and division (higher is better). */
    static int position(String tier, Integer division) {
        if (tier == null) return -1;
        return LADDER.indexOf(tier) * 10 + (division == null ? 9 : 5 - division);
    }

    static Result run(State start, List<Event> events) {
        return run(start, Set.of(), Map.of(), Map.of(), events);
    }

    static Result run(State start, Set<String> missedBefore, List<Event> events) {
        return run(start, missedBefore, Map.of(), Map.of(), events);
    }

    static Result run(State start, Set<String> missedBefore, Map<LocalDate, Integer> practicedBefore, List<Event> events) {
        return run(start, missedBefore, practicedBefore, Map.of(), events);
    }

    /**
     * Folds new events (sorted here by time; those before {@link #RANK_START}, and MISSED before {@link #PENALTY_START}, are
     * dropped) from {@code start}; {@code missedBefore}: assignments already MISSED in the ledger; {@code practicedBefore}: the
     * self-practice XP already in the ledger per Vietnam day, for the daily cap; {@code earnedBefore}: the SUBMIT + REDO XP already in
     * the ledger per assignment, so a redo only earns the gap.
     */
    static Result run(State start, Set<String> missedBefore, Map<LocalDate, Integer> practicedBefore, Map<String, Integer> earnedBefore,
            List<Event> events) {
        return run(start, Placement.NONE, List.of(), missedBefore, practicedBefore, earnedBefore, events);
    }

    /**
     * {@code placement}: placement games left after a rank reset; while any are left nothing earns XP and every game (a first
     * hand-in or a missed deadline) is won or lost, the last one settles the tier (see {@link #placed}). {@code boosts}: the admin's
     * events.
     */
    static Result run(State start, Placement placement, List<Boost> boosts, Set<String> missedBefore,
            Map<LocalDate, Integer> practicedBefore, Map<String, Integer> earnedBefore, List<Event> events) {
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
        Map<String, Integer> earned = new HashMap<>(earnedBefore);
        for (Event event : ordered) {
            State before = state;
            List<Reason> reasons = new ArrayList<>();
            if (placement.left() > 0) {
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
                state = apply(state, event, missed, practiced, earned, multiplier(boosts, event.at()), reasons);
            }
            int delta = reasons.stream().mapToInt(Reason::delta).sum();
            changes.add(new Change(event.assignmentId(), event.kind(), event.at(), delta, List.copyOf(reasons), state.lp(), state.tier(),
                    state.division(), event.attemptId()));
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

    /** One event; appends its reasons (they sum to the XP delta). */
    static State apply(State state, Event event, Set<String> missed, Map<LocalDate, Integer> practiced, List<Reason> reasons) {
        return apply(state, event, missed, practiced, new HashMap<>(), reasons);
    }

    static State apply(State state, Event event, Set<String> missed, Map<LocalDate, Integer> practiced, Map<String, Integer> earned,
            List<Reason> reasons) {
        return apply(state, event, missed, practiced, earned, 1, reasons);
    }

    /** {@code multiplier}: of an admin event; the extra positive XP is an EVENT_BONUS reason. */
    static State apply(State state, Event event, Set<String> missed, Map<LocalDate, Integer> practiced, Map<String, Integer> earned,
            double multiplier, List<Reason> reasons) {
        boolean wasMissed = missed.contains(event.assignmentId());
        switch (event.kind()) {
            case "PRACTICE" -> {
                LocalDate day = event.at().atZone(LeaderboardXp.ZONE).toLocalDate();
                int today = practiced.getOrDefault(day, 0);
                int xp = Math.min(practiceXp(event), Math.max(0, PRACTICE_DAILY_CAP - today));
                practiced.put(day, today + xp);
                reasons.add(new Reason("PRACTICE", xp));
            }
            case "MISSED" -> {
                missed.add(event.assignmentId());
                reasons.add(new Reason("MISSED", MISSED));
            }
            case "REDO" -> {
                handInReasons(event, wasMissed, reasons);
                int gain = reasons.stream().mapToInt(Reason::delta).sum();
                // BUG-105: a redo earns 90% of the gap above what the assignment already earned, so the total never passes a perfect
                // first try (and a retry never takes XP away); the reasons still sum to the delta.
                int base = event.at().isBefore(REDO_GAP_START) ? gain : gain - earned.getOrDefault(event.assignmentId(), 0);
                reasons.add(new Reason("REDO", retryXp(base) - gain));
            }
            default -> {
                handInReasons(event, wasMissed, reasons);
                int gain = reasons.stream().mapToInt(Reason::delta).sum();
                int bonus = (int) Math.round(gain * event.bonusPct() / 100.0);
                if (gain > 0 && bonus > 0) reasons.add(new Reason("PET_BONUS", bonus));
            }
        }
        int gained = reasons.stream().mapToInt(Reason::delta).sum();
        int boost = (int) Math.round(gained * (multiplier - 1));
        if (gained > 0 && boost > 0) reasons.add(new Reason("EVENT_BONUS", boost));
        int delta = reasons.stream().mapToInt(Reason::delta).sum();
        if ("SUBMIT".equals(event.kind()) || "REDO".equals(event.kind())) earned.merge(event.assignmentId(), delta, Integer::sum);
        // A series game: a first hand-in or a missed deadline; a redo or a hand-in after its MISSED is not a new game.
        boolean game = !"REDO".equals(event.kind()) && !"PRACTICE".equals(event.kind()) && !wasMissed;
        boolean won = "SUBMIT".equals(event.kind()) && event.score10() >= SERIES_WIN_SCORE;
        return move(state, delta, game, won);
    }

    /** The XP of a hand-in: accuracy, speed, on time, and the late and rushed penalties. */
    private static void handInReasons(Event event, boolean wasMissed, List<Reason> reasons) {
        reasons.add(new Reason("ACCURACY", accuracyXp(event.accuracy())));
        int speed = speedXp(event.accuracy(), event.taken(), event.expected());
        if (speed > 0) reasons.add(new Reason("SPEED", speed));
        // After MISSED the assignment was already charged: no on-time bonus and no late or rushed penalty.
        if (!event.late() && !wasMissed) reasons.add(new Reason("ON_TIME", ON_TIME));
        boolean penalties = !wasMissed && !event.at().isBefore(PENALTY_START);
        if (penalties && event.late()) reasons.add(new Reason("LATE", LATE));
        if (penalties && event.rushedTime() && event.score10() < 8) reasons.add(new Reason("RUSHED", RUSHED));
    }

    /** 90% of what the retry would earn as a first hand-in, never below 0. */
    static int retryXp(int handInXp) {
        return (int) Math.round(Math.max(0, handInXp) * RETRY_RATE);
    }

    /**
     * Self-practice (owner, 10/12/2026): a part earns what an assignment handed in on time would (accuracy 50 + on time 10 + speed
     * up to 15), times the share of correct answers; a part done before earns the retry rate of that. The daily cap applies after.
     */
    static int practiceXp(Event event) {
        int full = ACCURACY_XP + ON_TIME + speedXp(event.accuracy(), event.taken(), event.expected());
        int xp = (int) Math.round(full * event.accuracy());
        return event.retry() ? retryXp(xp) : xp;
    }

    private static State move(State state, int delta, boolean game, boolean won) {
        String tier = state.tier();
        Integer division = state.division();
        int shield = Math.max(0, state.shield() - 1);
        if (state.series()) {
            // XP is capped at a full division in a series and nobody drops out of it before it ends.
            int lp = Math.max(0, Math.min(divisionXp(tier), state.lp() + delta));
            if (!game) return new State(tier, division, lp, true, state.seriesWins(), state.seriesLosses(), shield);
            int wins = state.seriesWins() + (won ? 1 : 0);
            int losses = state.seriesLosses() + (won ? 0 : 1);
            if (wins >= SERIES_WINS) {
                String next = LADDER.get(LADDER.indexOf(tier) + 1);
                return new State(next, TOP.equals(next) ? null : 4, 0, false, 0, 0, SHIELD_GAMES);
            }
            if (losses > SERIES_GAMES - SERIES_WINS) return new State(tier, division, divisionXp(tier) / 2, false, 0, 0, shield);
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
            } else if (TOP.equals(tier)) {
                tier = "kc";
                division = 1;
                lp = divisionXp(tier) * 3 / 4;
            } else if (division < 4) {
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

    /** Self-practice XP a Vietnam day can give, the same for every tier (BUG-035; was half a division, 50 ... 300). */
    static final int PRACTICE_DAILY_CAP = 1000;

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
