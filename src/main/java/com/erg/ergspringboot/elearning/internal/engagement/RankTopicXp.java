package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Reason;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The topic XP of rank v3 and v4 (see {@link RankEngine#V3_START}): what a piece of work is worth, and what the ledger paid of it already. */
final class RankTopicXp {

    static final int MODULE_XP = 1500;
    /** Topic XP when the module of the work is unknown (a quiz outside the curriculum bank). */
    static final int TOPIC_XP_FALLBACK = 100;
    static final double BONUS_ACCURACY = 0.9;
    /** Self-practice XP a Vietnam day can give, the same for every tier (BUG-035; was half a division, 50 ... 300). */
    static final int PRACTICE_DAILY_CAP = 1000;

    /**
     * Rank v5 (owner, 25/12/2026): self-study pays the topic's XP once more at the first 100% of a week, so a part pays at most twice its
     * XP a week (this undoes "never for self-study" of v4). A Monday, so no week mixes the two rules.
     */
    static final Instant V5_START = LocalDate.of(2026, 12, 28).atStartOfDay(LeaderboardXp.ZONE).toInstant();

    /**
     * Rank v6 (owner, 27/12/2026, erg-system#539): work with more than half of the questions wrong, or rushed, earns 0 XP (a late one still
     * loses the late XP; the rushed penalty is gone), and a missed assignment costs more the higher the tier. From the night of its release on, 03:00 of 27/12.
     */
    static final Instant V6_START = LocalDate.of(2026, 12, 27).atTime(3, 0).atZone(LeaderboardXp.ZONE).toInstant();
    /** Exactly half right still earns XP. */
    static final double EARNS_FROM_ACCURACY = 0.5;

    private RankTopicXp() {
    }

    /** Rank v6: this hand-in, redo or self-study earns 0 XP. */
    static boolean earnsNothing(Event event) {
        return !event.at().isBefore(V6_START) && (event.accuracy() < EARNS_FROM_ACCURACY
                || event.rushedTime() && event.score10() < RankEngine.RUSHED_BELOW);
    }

    /** XP (negative) of a missed deadline: from v6 on times the percent of the student's tier (go 100 ... kc and ct 200). */
    static int missedXp(RankEngine.Rules rules, String tier, Instant at) {
        return at.isBefore(V6_START) ? rules.missed() : Math.round(rules.missed() * rules.tierPct(tier) / 100f);
    }

    /** 0 XP: tells the student why the work earned nothing. */
    private static void addLowAccuracy(Event event, List<Reason> reasons) {
        if (earnsNothing(event)) reasons.add(new Reason("LOW_ACCURACY", 0));
    }

    /**
     * What the ledger already paid, for rank v4. {@code work}: self-study attempt -> its quiz and part; {@code paid}: XP of that work
     * per {@link #weekKey}, without event XP; {@code bonus}: assignments whose 90% bonus was paid; {@code gameDays}: days whose
     * self-study series game was played; {@code games}: the series games of rank v7 ({@link RankTopicGames#games}).
     */
    record Paid(Map<String, String> work, Map<String, Integer> paid, Set<String> bonus, Set<LocalDate> gameDays, Map<String, Double> games) {
        static final Paid NONE = new Paid(Map.of(), Map.of(), Set.of(), Set.of());

        Paid(Map<String, String> work, Map<String, Integer> paid, Set<String> bonus, Set<LocalDate> gameDays) {
            this(work, paid, bonus, gameDays, Map.of());
        }

        Paid withGames(Map<String, Double> topicGames) {
            return new Paid(work, paid, bonus, gameDays, topicGames);
        }

        /** The score of the topic {@code event} completes, null when it is no series game (rank v7). */
        Double game(Event event) {
            return games.get(StudentRankService.factKey(event));
        }

        Paid copy() {
            return new Paid(work, new HashMap<>(paid), new HashSet<>(bonus), new HashSet<>(gameDays), games);
        }

        String weekKey(String attemptId, Instant at) {
            LocalDate day = at.atZone(LeaderboardXp.ZONE).toLocalDate();
            return work.getOrDefault(attemptId, attemptId) + "|" + day.with(java.time.DayOfWeek.MONDAY);
        }
    }

    /** XP a piece of {@code total} questions is worth: its share of the {@link #MODULE_XP} of a Module of {@code moduleQuestions}; 0 = unknown. */
    static int topicXp(Integer total, Integer moduleQuestions) {
        if (total == null || total <= 0 || moduleQuestions == null || moduleQuestions <= 0) return 0;
        return (int) Math.round(MODULE_XP * Math.min(total, moduleQuestions) / (double) moduleQuestions);
    }

    /** Rank v3: the topic's XP times the accuracy gained over the best before, plus the topic's XP once at the first 100%. */
    static int topicGain(Event event) {
        boolean firstFull = event.accuracy() >= 1 && event.bestBefore() < 1;
        return topicShare(event) + (firstFull ? topicOf(event) : 0);
    }

    private static int topicOf(Event event) {
        return event.topicXp() > 0 ? event.topicXp() : TOPIC_XP_FALLBACK;
    }

    /** The topic's XP times the accuracy gained over the best before. */
    static int topicShare(Event event) {
        if (earnsNothing(event)) return 0;
        return (int) Math.round(topicOf(event) * Math.max(0, event.accuracy() - event.bestBefore()));
    }

    /** Rank v4: the topic's XP once more per assignment from 90% on; a best of 100% before was paid by v3. From v6 on also why it earned nothing. */
    static void addBonus(Event event, Paid paid, List<Reason> reasons) {
        addLowAccuracy(event, reasons);
        if (event.accuracy() >= BONUS_ACCURACY && event.bestBefore() < 1 && paid.bonus().add(event.assignmentId())) {
            reasons.add(new Reason("BONUS_90", topicOf(event)));
        }
    }

    /** Rank v4: the topic's XP times the accuracy (from v5 on once more at 100%), less what this part was paid this week. */
    static int practiceOwed(Event event, Paid paid) {
        if (earnsNothing(event)) return 0;
        return Math.max(0, (int) Math.round(topicOf(event) * event.accuracy()) + practiceFull(event)
                - paid.paid().getOrDefault(paid.weekKey(event.assignmentId(), event.at()), 0));
    }

    /** Most XP one part of {@code total} questions pays in the week of {@code at}: once its XP, from v5 on twice. */
    static int practiceWeekMax(int total, Integer moduleQuestions, Instant at) {
        int xp = topicXp(total, moduleQuestions);
        return (xp > 0 ? xp : TOPIC_XP_FALLBACK) * (at.isBefore(V5_START) ? 1 : 2);
    }

    private static int practiceFull(Event event) {
        return event.accuracy() >= 1 && !event.at().isBefore(V5_START) ? topicOf(event) : 0;
    }

    /** The reasons of {@link #practiceOwed}. PRACTICE_REST: not a better run, only the rest of what a full day cut off. */
    static void addPractice(Event event, Paid paid, List<Reason> reasons) {
        int owed = practiceOwed(event, paid);
        int full = event.better() ? Math.min(owed, practiceFull(event)) : 0;
        reasons.add(new Reason(event.better() ? "PRACTICE" : "PRACTICE_REST", owed - full));
        if (full > 0) reasons.add(new Reason("PRACTICE_FULL", full));
        addLowAccuracy(event, reasons);
    }

    /**
     * XP a RUSHED penalty took from a hand-in before {@link RankEngine#V4_START}: all of it from a first hand-in, its retry share (with the
     * tier's percent of then) from a redo.
     * shortcut: the PET bonus and event XP on that part are left out (a few XP); exact replay if a student disputes it.
     */
    static int rushedCost(List<Reason> reasons, Instant at, Integer run, String tier) {
        int rushed = -reasons.stream().filter(r -> "RUSHED".equals(r.reason())).mapToInt(Reason::delta).sum();
        if (rushed <= 0 || reasons.stream().noneMatch(r -> "REDO".equals(r.reason()))) return Math.max(0, rushed);
        RankEngine.Rules rules = RankEngine.Rules.at(at);
        int base = reasons.stream().filter(r -> !Set.of("REDO", "TIER_BONUS", "EVENT_BONUS").contains(r.reason())).mapToInt(Reason::delta).sum();
        int times = run == null ? 2 : run;
        return (int) Math.round((retryXp(rules, base + rushed, times) - retryXp(rules, base, times)) * rules.tierPct(tier) / 100.0);
    }

    static int retryXp(RankEngine.Rules rules, int full, int run) {
        return (int) Math.round(Math.max(0, full) * rules.retryPct(run) / 100.0);
    }

    /** Self-practice: what an assignment handed in on time would earn at full marks, times the share of correct answers. */
    static int practiceXp(RankEngine.Rules rules, Event event) {
        int full = rules.accuracy() + rules.onTime() + RankEngine.speedXp(rules.speed(), event.accuracy(), event.taken(), event.expected());
        return (int) Math.round(full * event.accuracy());
    }
}
