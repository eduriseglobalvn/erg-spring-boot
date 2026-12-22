package com.erg.ergspringboot.common.response.elearning;

import java.util.List;

/** #272: the promotion series a teacher cancels or wins by hand, and the admin's make-up of the series stuck since 17/12/2026. */
public final class RankSeriesResponses {

    private RankSeriesResponses() {
    }

    /** The series of one student after a teacher's CANCEL or WIN; {@code promoted}: the win was the second one and moved the tier up. */
    public record RankSeriesStateResponse(String studentId, String action, String tierKey, Integer division, int lp, boolean inSeries,
                                          int seriesWins, int seriesLosses, int seriesGamesLeft, boolean promoted) {
    }

    public record RankSeriesSnapshotResponse(String tierKey, Integer division, int lp, boolean inSeries, int seriesWins, int seriesLosses) {
    }

    /** One series game replayed: {@code outcome} CONTINUE, PROMOTED or FAILED; wins and losses are those after the game. */
    public record RankSeriesGameResponse(String assignmentId, String title, String kind, String at, boolean won, boolean countedBefore,
                                         int seriesWins, int seriesLosses, String outcome) {
    }

    /** XP of one assignment or self-study that the series cap swallowed; {@code reason} is the line the student sees in the XP history. */
    public record RankSeriesCreditResponse(String assignmentId, String title, String kind, String at, int xp, String reason) {
    }

    /** {@code status}: CHANGED, NO_CHANGE, ALREADY_APPLIED or SKIPPED (with {@code note}: the anchor of the series was not found). */
    public record RankSeriesBackfillStudentResponse(String studentId, String name, String status, String note,
                                                    RankSeriesSnapshotResponse before, RankSeriesSnapshotResponse after, int xp,
                                                    List<RankSeriesGameResponse> games, List<RankSeriesCreditResponse> credits) {
    }

    public record RankSeriesBackfillResponse(boolean applied, String from, int students, int changed, int totalXp,
                                             List<RankSeriesBackfillStudentResponse> items) {
    }
}
