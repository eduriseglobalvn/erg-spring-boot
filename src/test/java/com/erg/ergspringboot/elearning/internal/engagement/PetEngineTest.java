package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Row;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.State;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class PetEngineTest {

    private static final Instant T0 = Instant.parse("2026-12-01T01:00:00Z");

    private static Instant at(int hours) {
        return T0.plus(Duration.ofHours(hours));
    }

    @Test
    void handInsWarmTheEggAndMissedCoolsItToZeroAtMost() {
        Result result = PetEngine.run(PetEngine.fresh(), List.of(
                Event.submit("a1", at(1), 6.5, false, false),  // 8 on time + round(5.2) = 13 points: 2 degrees
                Event.submit("a2", at(2), 9.0, false, true),   // 8 + 8 + 4 early = 20 points: 2
                Event.submit("a3", at(3), 7.0, true, true),    // late: score only, never early = 6 points: 1
                Event.submit("a4", at(4), 0, true, false),     // late zero: 0
                Event.missed("a5", at(5))));                   // -1
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(2, 2, 1, 0, -1);
        assertThat(result.rows()).extracting(Row::seedsDelta).containsExactly(1, 3, 0, 0, 0);
        assertThat(result.state().warmth()).isEqualTo(4);
        assertThat(result.state().seeds()).isEqualTo(4);
        assertThat(PetEngine.run(PetEngine.fresh(), List.of(Event.missed("m", at(1)))).rows().get(0).warmthDelta()).isZero();
    }

    @Test
    void theHatchingHandInOnlyHatchesThenHandInsGrowWithTheStageBonus() {
        Result result = PetEngine.run(new State(29, null, 0, 0, false), List.of(
                Event.submit("h", at(1), 10, false, false),
                Event.submit("g", at(2), 10, false, true)));
        assertThat(result.rows().get(0)).extracting(Row::warmthDelta, Row::growthDelta, Row::bonusPct).containsExactly(1, 0, 0);
        assertThat(result.rows().get(1)).extracting(Row::growthDelta, Row::bonusPct).containsExactly(18, 3);
        assertThat(result.state().hatchedAt()).isEqualTo(at(1));
        assertThat(result.state().warmth()).isEqualTo(PetEngine.HATCH);
    }

    @Test
    void missedMakesTheHatchedPetSadUntilTheNextHandInWhichGetsNoBonus() {
        State hatched = new State(30, T0, 60, 0, false);
        Result result = PetEngine.run(hatched, List.of(
                Event.missed("m", at(1)),
                Event.submit("x", at(2), 9, false, false),
                Event.submit("y", at(3), 9, false, false)));
        assertThat(result.rows()).extracting(Row::bonusPct).containsExactly(0, 0, 5);
        assertThat(result.rows()).extracting(Row::growthDelta).containsExactly(0, 14, 14);
        assertThat(result.state().sad()).isFalse();
        assertThat(PetEngine.run(hatched, List.of(Event.missed("m", at(1)))).state().sad()).isTrue();
    }

    @Test
    void stagesFullnessAndBonus() {
        assertThat(List.of(0, 59, 60, 179, 180, 400, 750, 1199, 1200, 5000).stream().map(PetEngine::stage).toList())
                .containsExactly(1, 1, 2, 2, 3, 4, 5, 5, 6, 6);
        assertThat(PetEngine.bonusPct(new State(30, T0, 1200, 0, false))).isEqualTo(15);
        assertThat(PetEngine.bonusPct(new State(30, T0, 1200, 0, true))).isZero();
        assertThat(PetEngine.bonusPct(new State(29, null, 0, 0, false))).isZero();
        assertThat(PetEngine.fullness(100, T0, at(24))).isEqualTo(80);
        assertThat(PetEngine.fullness(100, T0, at(12))).isEqualTo(90);
        assertThat(PetEngine.fullness(60, T0, at(24 * 5))).isZero();
    }

    @Test
    void theRankAddsThePetBonusOnlyToPositiveDeltasAfterPlacement() {
        RankEngine.State ranked = new RankEngine.State("bac", 3, 10, 3, 27, 0);
        List<RankEngine.Reason> reasons = new ArrayList<>();
        RankEngine.apply(ranked, RankEngine.Event.submit("a", T0, 10, false, false).withBonus(10), new HashSet<>(), reasons);
        assertThat(reasons).containsExactly(new RankEngine.Reason("SUBMIT", 25), new RankEngine.Reason("PET_BONUS", 3));

        reasons.clear();
        RankEngine.apply(ranked, RankEngine.Event.submit("b", T0, 9, true, false).withBonus(10), new HashSet<>(), reasons);
        assertThat(reasons).extracting(RankEngine.Reason::reason).doesNotContain("PET_BONUS");

        reasons.clear();
        RankEngine.apply(RankEngine.fresh(), RankEngine.Event.submit("c", T0, 10, false, false).withBonus(15), new HashSet<>(), reasons);
        assertThat(reasons).containsExactly(new RankEngine.Reason("PLACEMENT", 0));
    }
}
