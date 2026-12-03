package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The LP rules of the owner's spec (03/12/2026). */
class RankEngineTest {

    private static final Instant T0 = Instant.parse("2026-10-01T03:00:00Z");

    @Test
    void submitPointsFollowTheTable() {
        assertThat(RankEngine.submitPoints(10)).isEqualTo(25);
        assertThat(RankEngine.submitPoints(8)).isEqualTo(17);
        assertThat(RankEngine.submitPoints(5)).isEqualTo(5);
        assertThat(RankEngine.submitPoints(3.75)).isZero();
        assertThat(RankEngine.submitPoints(0)).isEqualTo(-15);
    }

    @Test
    void rushedIsUnderThirtyPercentOfTheLimitOrFifteenSecondsPerQuestion() {
        Instant start = T0;
        assertThat(RankEngine.rushedTime(start, start.plusSeconds(170), 10, 20)).isTrue();   // 30% of 10 min = 180 s
        assertThat(RankEngine.rushedTime(start, start.plusSeconds(180), 10, 20)).isFalse();
        assertThat(RankEngine.rushedTime(start, start.plusSeconds(140), null, 10)).isTrue(); // 10 questions x 15 s
        assertThat(RankEngine.rushedTime(start, start.plusSeconds(150), null, 10)).isFalse();
        assertThat(RankEngine.rushedTime(null, start, 10, 10)).isFalse();
    }

    @Test
    void placementAveragesThreeGamesWithMissedAsZero() {
        assertThat(RankEngine.placementTier(4.99)).isEqualTo("go");
        assertThat(RankEngine.placementTier(5)).isEqualTo("sat");
        assertThat(RankEngine.placementTier(6.5)).isEqualTo("dong");
        assertThat(RankEngine.placementTier(8)).isEqualTo("bac");
        assertThat(RankEngine.placementTier(9.5)).isEqualTo("vang");

        Result result = RankEngine.run(RankEngine.fresh(), List.of(submit("a1", 0, 10), submit("a2", 1, 10), Event.missed("a3", at(2))));
        assertThat(result.state()).extracting(State::tier, State::division, State::lp).containsExactly("dong", 4, 0); // (10 + 10 + 0) / 3
        assertThat(result.changes()).allSatisfy(change -> assertThat(change.reasons()).containsExactly(new RankEngine.Reason("PLACEMENT", 0)));
        assertThat(result.moves()).singleElement().satisfies(move -> assertThat(move.kind()).isEqualTo("PLACED"));
        assertThat(RankEngine.run(RankEngine.fresh(), List.of(submit("a1", 0, 10), submit("a2", 1, 10))).state().placementRemaining()).isEqualTo(1);
    }

    @Test
    void lateHandInAfterMissedCountsOnlyItsSubmitPoints() {
        State start = new State("bac", 2, 50, 3, 0, 0);
        Result result = RankEngine.run(start, List.of(Event.missed("a1", at(0)), Event.submit("a1", at(1), 10, true, false)));
        assertThat(result.changes()).extracting(RankEngine.Change::delta).containsExactly(-50, 25);
        assertThat(result.state().lp()).isEqualTo(25);
        assertThat(result.changes().get(1).reasons()).containsExactly(new RankEngine.Reason("SUBMIT", 25));
        // A MISSED already in the ledger (an earlier append) has the same effect.
        Result later = RankEngine.run(start, Set.of("a1"), List.of(Event.submit("a1", at(1), 5, true, true)));
        assertThat(later.changes().getFirst().reasons()).containsExactly(new RankEngine.Reason("SUBMIT", 5));
    }

    @Test
    void missedSortsBeforeASubmitAtTheSameTime() {
        Result result = RankEngine.run(new State("bac", 2, 50, 3, 0, 0),
                List.of(Event.submit("a1", at(0), 10, true, false), Event.missed("a1", at(0))));
        assertThat(result.changes()).extracting(RankEngine.Change::kind).containsExactly("MISSED", "SUBMIT");
        assertThat(result.changes()).extracting(RankEngine.Change::delta).containsExactly(-50, 25);
    }

    @Test
    void noHandInLosesAsMuchAsMissing() {
        Result worst = RankEngine.run(new State("bac", 2, 50, 3, 0, 0), List.of(Event.submit("a1", at(0), 0, true, true)));
        assertThat(worst.changes().getFirst().delta()).isEqualTo(-45).isGreaterThan(RankEngine.MISSED);
        assertThat(RankEngine.MISSED).isEqualTo(-50);
    }

    @Test
    void oneAssignmentCanCarrySeveralReasons() {
        Result result = RankEngine.run(new State("bac", 2, 50, 3, 0, 0), List.of(Event.submit("a1", at(0), 5, true, true)));
        assertThat(result.changes().getFirst().reasons()).containsExactly(
                new RankEngine.Reason("SUBMIT", 5), new RankEngine.Reason("LATE", -20), new RankEngine.Reason("RUSHED", -10));
        assertThat(result.changes().getFirst().delta()).isEqualTo(-25);
        Result low = RankEngine.run(new State("bac", 2, 50, 3, 0, 0), List.of(Event.submit("a1", at(0), 1, false, false)));
        assertThat(low.changes().getFirst().reasons()).containsExactly(new RankEngine.Reason("LOW_SCORE", -11));
        Result rushedButGood = RankEngine.run(new State("bac", 2, 50, 3, 0, 0), List.of(Event.submit("a1", at(0), 8, false, true)));
        assertThat(rushedButGood.changes().getFirst().delta()).isEqualTo(17);
    }

    @Test
    void promotionKeepsTheRestAndKcOneGoesToCtWithItsLp() {
        State up = RankEngine.run(new State("bac", 2, 90, 3, 0, 0), List.of(submit("a1", 0, 10))).state();
        assertThat(up).extracting(State::tier, State::division, State::lp).containsExactly("bac", 1, 15);
        Result toCt = RankEngine.run(new State("kc", 1, 90, 3, 0, 0), List.of(submit("a1", 0, 10)));
        assertThat(toCt.state()).extracting(State::tier, State::division, State::lp).containsExactly("ct", null, 15);
        assertThat(toCt.state().shield()).isEqualTo(RankEngine.SHIELD_GAMES);
        assertThat(toCt.moves()).singleElement().satisfies(move -> assertThat(move.kind()).isEqualTo("PROMOTED"));
        State ct = RankEngine.run(new State("ct", null, 400, 3, 0, 0), List.of(submit("a1", 0, 10))).state();
        assertThat(ct.lp()).isEqualTo(425); // no cap
    }

    @Test
    void demotionGivesSeventyFiveLpAndGoFourIsTheFloor() {
        assertThat(RankEngine.run(new State("bac", 2, 10, 3, 0, 0), List.of(Event.missed("a1", at(0)))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("bac", 3, 75);
        assertThat(RankEngine.run(new State("bac", 4, 10, 3, 0, 0), List.of(Event.missed("a1", at(0)))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("dong", 1, 75);
        assertThat(RankEngine.run(new State("ct", null, 10, 3, 0, 0), List.of(Event.missed("a1", at(0)))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("kc", 1, 75);
        assertThat(RankEngine.run(new State("go", 4, 10, 3, 0, 0), List.of(Event.missed("a1", at(0)))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("go", 4, 0);
    }

    @Test
    void theShieldHoldsTheNewTierForThreeGames() {
        State promoted = RankEngine.run(new State("bac", 1, 95, 3, 0, 0), List.of(submit("a0", 0, 10))).state();
        assertThat(promoted).extracting(State::tier, State::division, State::shield).containsExactly("vang", 4, 3);
        List<Event> misses = new ArrayList<>();
        for (int i = 1; i <= 4; i++) misses.add(Event.missed("m" + i, at(i)));
        Result result = RankEngine.run(promoted, misses);
        // Three shielded games stay at vang 4 / 0 LP; the fourth drops to bac 1.
        assertThat(result.changes()).extracting(RankEngine.Change::tier).containsExactly("vang", "vang", "vang", "bac");
        assertThat(result.changes()).extracting(RankEngine.Change::lpAfter).containsExactly(0, 0, 0, 75);
    }

    @Test
    void seasonsFollowTheTermWindowAndResetSoftly() {
        Season hk1 = Season.at(T0);
        assertThat(hk1.key()).isEqualTo("2026-2027-HK1");
        assertThat(hk1.label()).isEqualTo("Mùa HK1 2026–2027");
        assertThat(hk1.startsOn()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(hk1.endsOn()).isEqualTo(LocalDate.of(2027, 1, 15));
        Season hk2 = Season.at(Instant.parse("2027-03-01T00:00:00Z"));
        assertThat(hk2.key()).isEqualTo("2026-2027-HK2");
        assertThat(hk2.endsOn()).isEqualTo(LocalDate.of(2027, 8, 31));
        assertThat(hk2.previous()).isEqualTo(hk1);

        assertThat(RankEngine.seasonStart(new State("ct", null, 900, 3, 0, 0))).extracting(State::tier, State::division, State::lp)
                .containsExactly("kc", 4, 0);
        assertThat(RankEngine.seasonStart(new State("go", 1, 50, 3, 0, 0))).extracting(State::tier, State::division)
                .containsExactly("go", 4);
        assertThat(RankEngine.seasonStart(new State(null, null, 0, 2, 9, 0)).placing()).isTrue();
    }

    @Test
    void reasonsRoundTripThroughTheirText() {
        List<RankEngine.Reason> reasons = List.of(new RankEngine.Reason("SUBMIT", 5), new RankEngine.Reason("LATE", -20));
        assertThat(RankEngine.reasonsText(reasons)).isEqualTo("SUBMIT:5,LATE:-20");
        assertThat(RankEngine.parseReasons("SUBMIT:5,LATE:-20")).isEqualTo(reasons);
    }

    private static Event submit(String assignmentId, int hour, double score10) {
        return Event.submit(assignmentId, at(hour), score10, false, false);
    }

    private static Instant at(int hour) {
        return T0.plusSeconds(hour * 3600L);
    }
}
