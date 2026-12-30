package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.Instant;

/** The titles of the best Cao thủ, by their seat in the school + grade (ties broken by student id). */
final class RankSeats {

    static final int CHALLENGER_SEATS = 10;
    /** Đại cao thủ: the seats after Thách đấu up to this one (erg-system#296). */
    static final int GRANDMASTER_SEATS = 50;

    private RankSeats() {
    }

    /** XP climbed from the bottom of the ladder to here: orders the ranks, and the difference of two is the XP between them. */
    static int standing(String tier, Integer division, int lp) {
        int at = RankEngine.LADDER.indexOf(tier);
        if (at < 0) return 0;
        int below = RankEngine.LADDER.subList(0, at).stream().mapToInt(t -> 4 * RankEngine.divisionXp(t)).sum();
        if (RankEngine.TOP.equals(tier)) return below + lp;
        // A full division I waits for its promotion series: still below the next tier.
        return below + (division == null ? 0 : 4 - division) * RankEngine.divisionXp(tier) + Math.min(lp, RankEngine.divisionXp(tier) - 1);
    }

    /** Thách đấu. */
    static boolean challenger(String tier, Integer seat) {
        return RankEngine.TOP.equals(tier) && seat != null && seat <= CHALLENGER_SEATS;
    }

    /** Đại cao thủ. */
    static boolean grandmaster(String tier, Integer seat) {
        return RankEngine.TOP.equals(tier) && seat != null && seat > CHALLENGER_SEATS && seat <= GRANDMASTER_SEATS;
    }

    /**
     * Games of a series: 3; from {@link RankTopicXp#V5_START} the series above Bạch kim (to Kim cương, Cao thủ) take 5
     * (owner, 25/12/2026). A pupil without a tier yet has no series, so the usual 3.
     */
    static int seriesGames(String tier, Instant at) {
        return tier != null && RankEngine.LADDER.indexOf(tier) > RankEngine.LADDER.indexOf(RankEngine.SERIES_FROM)
                && !at.isBefore(RankTopicXp.V5_START) ? 5 : 3;
    }

    /** Wins a series of {@code games} needs: more than half, so 2 of 3 and 3 of 5. */
    static int seriesWinsNeeded(int games) {
        return games / 2 + 1;
    }
}
