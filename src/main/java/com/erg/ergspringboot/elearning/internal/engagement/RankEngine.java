package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * League points of the student rank (owner's spec 03/12/2026), pure: the state is a fold of the counted assignments, each new
 * batch in time order. Each assignment counts once, on the first graded hand-in; a deadline without a hand-in by
 * {@link #MISSED_AFTER} is MISSED.
 */
final class RankEngine {

    /** Low to high; ct has no divisions. */
    static final List<String> LADDER = List.of("go", "sat", "dong", "bac", "vang", "bk", "kc", "ct");
    static final String TOP = "ct";
    static final int PLACEMENT_GAMES = 3;
    static final int SHIELD_GAMES = 3;
    static final int CHALLENGER_SEATS = 10;
    /** A deadline becomes MISSED this long after it passed (the sweep's period); a hand-in before that is only LATE. */
    static final Duration MISSED_AFTER = Duration.ofMinutes(15);

    static final int LATE = -20;
    static final int RUSHED = -10;
    /** Owner's rule: skipping is the largest penalty; the worst hand-in is -15 - 20 - 10 = -45. */
    static final int MISSED = -50;

    /** tier null: placement, with {@code placementGames} played and their score sum. */
    record State(String tier, Integer division, int lp, int placementGames, double placementSum, int shield) {
        boolean placing() {
            return tier == null;
        }

        int placementRemaining() {
            return placing() ? PLACEMENT_GAMES - placementGames : 0;
        }
    }

    /** kind SUBMIT (score10, late, rushedTime, the PET's {@code bonusPct}) or MISSED. */
    record Event(String assignmentId, String kind, Instant at, double score10, boolean late, boolean rushedTime, int bonusPct) {
        static Event missed(String assignmentId, Instant at) {
            return new Event(assignmentId, "MISSED", at, 0, false, false, 0);
        }

        static Event submit(String assignmentId, Instant at, double score10, boolean late, boolean rushedTime) {
            return new Event(assignmentId, "SUBMIT", at, score10, late, rushedTime, 0);
        }

        Event withBonus(int pct) {
            return new Event(assignmentId, kind, at, score10, late, rushedTime, pct);
        }
    }

    record Reason(String reason, int delta) { }

    record Change(String assignmentId, String kind, Instant at, int delta, List<Reason> reasons, int lpAfter, String tier, Integer division) { }

    /** kind PROMOTED, DEMOTED or PLACED; {@code changeIndex}: the change that caused it (-1: the season reset). */
    record Move(String kind, String fromKey, Integer fromDivision, String toKey, Integer toDivision, Instant at, int changeIndex) { }

    record Result(State state, List<Change> changes, List<Move> moves, Set<String> tiersReached) { }

    /** A season, {@code [start, end)} in Vietnam time: HK1 1 Sep - 15 Jan, HK2 16 Jan - 31 Aug (the TERM board). */
    record Season(String key, String label, ZonedDateTime start, ZonedDateTime end) {
        static Season at(Instant at) {
            LeaderboardXp.Window window = LeaderboardXp.window(LeaderboardXp.Period.TERM, at.atZone(LeaderboardXp.ZONE));
            boolean termOne = window.start().getMonthValue() == 9;
            int yearStart = termOne ? window.start().getYear() : window.start().getYear() - 1;
            String term = termOne ? "HK1" : "HK2";
            return new Season(yearStart + "-" + (yearStart + 1) + "-" + term, "Mùa " + term + " " + yearStart + "–" + (yearStart + 1),
                    window.start(), window.end());
        }

        Season previous() {
            return at(start.minusDays(1).toInstant());
        }

        LocalDate startsOn() {
            return start.toLocalDate();
        }

        LocalDate endsOn() {
            return end.toLocalDate().minusDays(1);
        }
    }

    private RankEngine() {
    }

    static State fresh() {
        return new State(null, null, 0, 0, 0, 0);
    }

    /** Soft reset into a new season: one tier down, division 4, 0 LP (go stays go 4); an unplaced student places again. */
    static State seasonStart(State previous) {
        if (previous == null || previous.placing()) return fresh();
        int index = LADDER.indexOf(previous.tier());
        return new State(LADDER.get(Math.max(0, index - 1)), 4, 0, 0, 0, 0);
    }

    /** SUBMIT base: round(4s - 15), clamped to [-15, +25]. */
    static int submitPoints(double score10) {
        return (int) Math.max(-15, Math.min(25, Math.round(4 * score10 - 15)));
    }

    /** Under 30% of the time limit, or without a limit under 15 s per question. */
    static boolean rushedTime(Instant startedAt, Instant submittedAt, Integer maxDurationMinutes, Integer totalQuestions) {
        if (startedAt == null || submittedAt == null) return false;
        long seconds = Duration.between(startedAt, submittedAt).toSeconds();
        if (maxDurationMinutes != null && maxDurationMinutes > 0) return seconds < maxDurationMinutes * 60L * 0.3;
        return totalQuestions != null && totalQuestions > 0 && seconds < totalQuestions * 15L;
    }

    /** Placement average to the starting tier, division 4. */
    static String placementTier(double average) {
        if (average < 5) return "go";
        if (average < 6.5) return "sat";
        if (average < 8) return "dong";
        if (average < 9.5) return "bac";
        return "vang";
    }

    /** Ordering position of a tier and division (higher is better); placement is -1. */
    static int position(String tier, Integer division) {
        if (tier == null) return -1;
        return LADDER.indexOf(tier) * 10 + (division == null ? 9 : 5 - division);
    }

    static Result run(State start, List<Event> events) {
        return run(start, Set.of(), events);
    }

    /** Folds new events (sorted here by time) from {@code start}; {@code missedBefore}: assignments already MISSED in the ledger. */
    static Result run(State start, Set<String> missedBefore, List<Event> events) {
        List<Event> ordered = new ArrayList<>(events);
        ordered.sort((a, b) -> a.at().compareTo(b.at()) != 0 ? a.at().compareTo(b.at())
                : a.assignmentId().compareTo(b.assignmentId()) != 0 ? a.assignmentId().compareTo(b.assignmentId())
                : a.kind().compareTo(b.kind())); // MISSED before SUBMIT
        State state = start;
        List<Change> changes = new ArrayList<>();
        List<Move> moves = new ArrayList<>();
        Set<String> reached = new LinkedHashSet<>();
        if (!state.placing()) reached.add(state.tier());
        Set<String> missed = new HashSet<>(missedBefore);
        for (Event event : ordered) {
            State before = state;
            List<Reason> reasons = new ArrayList<>();
            state = apply(state, event, missed, reasons);
            int delta = reasons.stream().mapToInt(Reason::delta).sum();
            changes.add(new Change(event.assignmentId(), event.kind(), event.at(), delta, List.copyOf(reasons), state.lp(), state.tier(), state.division()));
            if (!state.placing()) reached.add(state.tier());
            if (position(before.tier(), before.division()) != position(state.tier(), state.division())) {
                boolean up = position(state.tier(), state.division()) > position(before.tier(), before.division());
                String kind = before.placing() ? "PLACED" : up ? "PROMOTED" : "DEMOTED";
                moves.add(new Move(kind, before.tier(), before.division(), state.tier(), state.division(), event.at(), changes.size() - 1));
            }
        }
        return new Result(state, changes, moves, reached);
    }

    /** One event; appends its reasons (they sum to the LP delta). */
    static State apply(State state, Event event, Set<String> missed, List<Reason> reasons) {
        boolean wasMissed = missed.contains(event.assignmentId());
        if ("MISSED".equals(event.kind())) missed.add(event.assignmentId());
        if (state.placing()) {
            // A hand-in after MISSED was already played as a 0 in placement.
            if (wasMissed) {
                reasons.add(new Reason("PLACEMENT", 0));
                return state;
            }
            int games = state.placementGames() + 1;
            double sum = state.placementSum() + ("MISSED".equals(event.kind()) ? 0 : event.score10());
            reasons.add(new Reason("PLACEMENT", 0));
            if (games < PLACEMENT_GAMES) return new State(null, null, 0, games, sum, 0);
            return new State(placementTier(sum / games), 4, 0, games, sum, 0);
        }
        if ("MISSED".equals(event.kind())) {
            reasons.add(new Reason("MISSED", MISSED));
        } else {
            int base = submitPoints(event.score10());
            reasons.add(new Reason(base < 0 ? "LOW_SCORE" : "SUBMIT", base));
            // After MISSED only SUBMIT counts.
            if (!wasMissed && event.late()) reasons.add(new Reason("LATE", LATE));
            if (!wasMissed && event.rushedTime() && event.score10() < 8) reasons.add(new Reason("RUSHED", RUSHED));
            int gain = reasons.stream().mapToInt(Reason::delta).sum();
            int bonus = (int) Math.round(gain * event.bonusPct() / 100.0);
            if (gain > 0 && bonus > 0) reasons.add(new Reason("PET_BONUS", bonus));
        }
        int delta = reasons.stream().mapToInt(Reason::delta).sum();
        return move(state, delta);
    }

    private static State move(State state, int delta) {
        String tier = state.tier();
        Integer division = state.division();
        int lp = state.lp() + delta;
        boolean shielded = state.shield() > 0;
        int shield = Math.max(0, state.shield() - 1);
        while (lp >= 100 && !TOP.equals(tier)) {
            lp -= 100;
            if (division > 1) {
                division--;
            } else {
                tier = LADDER.get(LADDER.indexOf(tier) + 1);
                division = TOP.equals(tier) ? null : 4;
                shield = SHIELD_GAMES;
            }
        }
        if (lp < 0) {
            boolean leavesTier = TOP.equals(tier) || division == 4;
            if (shielded && leavesTier || "go".equals(tier) && division == 4) {
                lp = 0;
            } else if (TOP.equals(tier)) {
                tier = "kc";
                division = 1;
                lp = 75;
            } else if (division < 4) {
                division++;
                lp = 75;
            } else {
                tier = LADDER.get(LADDER.indexOf(tier) - 1);
                division = 1;
                lp = 75;
            }
        }
        return new State(tier, division, lp, state.placementGames(), state.placementSum(), shield);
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
