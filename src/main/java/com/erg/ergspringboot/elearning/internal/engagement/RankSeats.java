package com.erg.ergspringboot.elearning.internal.engagement;

/** The titles of the best Cao thủ, by their seat in the school + grade (ties broken by student id). */
final class RankSeats {

    static final int CHALLENGER_SEATS = 10;
    /** Đại cao thủ: the seats after Thách đấu up to this one (erg-system#296). */
    static final int GRANDMASTER_SEATS = 50;

    private RankSeats() {
    }

    /** Thách đấu. */
    static boolean challenger(String tier, Integer seat) {
        return RankEngine.TOP.equals(tier) && seat != null && seat <= CHALLENGER_SEATS;
    }

    /** Đại cao thủ. */
    static boolean grandmaster(String tier, Integer seat) {
        return RankEngine.TOP.equals(tier) && seat != null && seat > CHALLENGER_SEATS && seat <= GRANDMASTER_SEATS;
    }
}
