package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Hunger;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Row;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.State;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PetEngineTest {

    // 08:00 in Asia/Ho_Chi_Minh on 01/12/2026.
    private static final Instant T0 = Instant.parse("2026-12-01T01:00:00Z");
    private static final LocalDate D0 = LocalDate.parse("2026-12-01");

    private static Instant at(int hours) {
        return T0.plus(Duration.ofHours(hours));
    }

    private static State egg(int warmth) {
        return new State(warmth, null, 0, 0, false, 100, 0, null);
    }

    private static State hatched(int growth, boolean sad, int fullness) {
        return new State(PetEngine.HATCH_UNITS, T0, growth, 0, sad, fullness, 0, null);
    }

    @Test
    void onlyAHandInAboveEightFillsAStepAndMissedTakesNothingBack() {
        Result result = PetEngine.run(PetEngine.fresh(), List.of(
                Event.submit("a1", at(1), 6.5, false, false),
                Event.submit("a2", at(2), 9.0, false, true),
                Event.submit("a3", at(3), 8.0, false, false),
                Event.submit("a4", at(4), 8.1, true, false),
                Event.missed("a5", at(5))), Set.of());
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(0, 1, 0, 1, 0);
        assertThat(result.rows()).extracting(Row::seedsDelta).containsExactly(1, 3, 2, 0, 0);
        assertThat(result.state().warmth()).isEqualTo(2);
        assertThat(result.state().streak()).isEqualTo(1);
        assertThat(PetEngine.run(PetEngine.fresh(), List.of(Event.missed("m", at(1))), Set.of()).rows().get(0).warmthDelta()).isZero();
    }

    @Test
    void theFirstHandInOfTheNextDayKeepsTheStreakAndTheSecondDayGivesAStep() {
        Result result = PetEngine.run(egg(0), List.of(
                Event.submit("a", at(0), 9, false, false),
                Event.submit("b", at(24), 9, false, false),
                Event.submit("c", at(25), 9, false, false)), Set.of());
        assertThat(result.rows()).extracting(r -> r.event().kind()).containsExactly("SUBMIT", "SUBMIT", "STREAK", "SUBMIT");
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(1, 1, 5, 1);
        assertThat(result.rows().get(2).streak()).isEqualTo(2);
        assertThat(result.state()).extracting(State::warmth, State::streak, State::streakDay).containsExactly(8, 2, D0.plusDays(1));
    }

    @Test
    void aDayWithOpenWorkAndNoHandInBreaksTheStreakButADayWithoutWorkDoesNot() {
        State onStreak = new State(5, null, 0, 0, false, 100, 4, D0);
        Result kept = PetEngine.run(onStreak, List.of(Event.submit("a", at(48), 9, false, false)), Set.of());
        assertThat(kept.state().streak()).isEqualTo(5);
        assertThat(kept.state().warmth()).isEqualTo(6);

        Result broken = PetEngine.run(onStreak, List.of(Event.submit("a", at(48), 9, false, false)), Set.of(D0.plusDays(1)));
        assertThat(broken.rows()).hasSize(1);
        assertThat(broken.state()).extracting(State::warmth, State::streak).containsExactly(6, 1);
    }

    @Test
    void anEggAlreadyPastHatchHatchesOnTheNextHandInWhateverItsScore() {
        Result result = PetEngine.run(egg(PetEngine.HATCH_UNITS + 15), List.of(Event.submit("h", at(1), 3, false, false)), Set.of());
        assertThat(result.rows().get(0).warmthDelta()).isZero();
        assertThat(result.state().hatchedAt()).isEqualTo(at(1));
        assertThat(result.state().warmth()).isEqualTo(PetEngine.HATCH_UNITS + 15);
    }

    @Test
    void theHatchingHandInHatchesThenHandInsGrowByTwiceTheirScoreWithTheStageBonus() {
        Result result = PetEngine.run(egg(PetEngine.HATCH_UNITS - 1), List.of(
                Event.submit("h", at(1), 10, false, false),
                Event.submit("g", at(2), 10, false, true),
                Event.submit("k", at(26), 7.25, false, false)), Set.of());
        assertThat(result.rows().get(0)).extracting(Row::warmthDelta, Row::growthDelta, Row::bonusPct).containsExactly(1, 0, 0);
        assertThat(result.rows().get(1)).extracting(Row::growthDelta, Row::bonusPct).containsExactly(20, 3);
        // k is the next day's first hand-in: 7.25 x 2 rounds to 15 (14.5 rounds up), and its STREAK row adds nothing.
        assertThat(result.rows().subList(2, 4)).extracting(Row::growthDelta).containsExactly(15, 0);
        assertThat(result.state().growth()).isEqualTo(35);
        assertThat(result.state().hatchedAt()).isEqualTo(at(1));
        assertThat(result.state().fullness()).isEqualTo(100);
        assertThat(result.state().warmth()).isEqualTo(PetEngine.HATCH_UNITS);
    }

    @Test
    void missedMakesTheHatchedPetSadAndHungrierUntilTheNextHandInWhichGetsNoBonus() {
        State pet = hatched(200, false, 100);
        Result result = PetEngine.run(pet, List.of(
                Event.missed("m", at(1)),
                Event.submit("x", at(2), 9, false, false),
                Event.submit("y", at(3), 9, false, false)), Set.of());
        assertThat(result.rows()).extracting(Row::bonusPct).containsExactly(0, 0, 5);
        assertThat(result.rows()).extracting(Row::growthDelta).containsExactly(0, 18, 18);
        assertThat(result.state().sad()).isFalse();
        assertThat(result.state().fullness()).isEqualTo(80);
        assertThat(PetEngine.run(pet, List.of(Event.missed("m", at(1))), Set.of()).state().sad()).isTrue();
    }

    @Test
    void aDayWithAHandInFillsAStepAndEverySecondStreakDayAnotherUpToFiftyBUG096() {
        Result result = PetEngine.run(egg(0), List.of(
                Event.day(at(0)), Event.submit("a", at(0), 9, false, false),
                Event.day(at(24)), Event.submit("b", at(24), 5, false, false),
                Event.day(at(48)), Event.submit("c", at(48), 5, false, false)), Set.of());
        // DAY before SUBMIT on ties (null assignment first); the second day's STREAK row (streak 2) adds a step, the third's not.
        assertThat(result.rows()).extracting(r -> r.event().kind())
                .containsExactly("DAY", "SUBMIT", "DAY", "SUBMIT", "STREAK", "DAY", "SUBMIT", "STREAK");
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(5, 1, 5, 0, 5, 5, 0, 0);
        assertThat(result.state().warmth()).isEqualTo(21);

        Result capped = PetEngine.run(egg(PetEngine.HATCH_UNITS - 2), List.of(Event.day(at(0)), Event.day(at(24))), Set.of());
        assertThat(capped.rows()).singleElement().extracting(Row::warmthDelta).isEqualTo(2);
        assertThat(capped.state().hatchedAt()).isEqualTo(at(0));
        assertThat(capped.state().warmth()).isEqualTo(PetEngine.HATCH_UNITS);
    }

    @Test
    void theDrawIsCFiftyFiveBThirtyATwelveSThreeAndStartersAreTheATier() {
        assertThat(PetEngine.TIERS.get("A")).containsExactlyInAnyOrderElementsOf(PetEngine.STARTER);
        Map<String, String> tierOf = new java.util.HashMap<>();
        PetEngine.TIERS.forEach((tier, species) -> species.forEach(s -> tierOf.put(s, tier)));
        Map<String, Integer> counts = new java.util.HashMap<>();
        Random random = new Random(42);
        int n = 100_000;
        for (int i = 0; i < n; i++) {
            String species = PetEngine.draw(random);
            assertThat(PetEngine.SPECIES).contains(species);
            counts.merge(tierOf.get(species), 1, Integer::sum);
        }
        assertThat(counts.get("C") / (double) n).isCloseTo(0.55, org.assertj.core.data.Offset.offset(0.01));
        assertThat(counts.get("B") / (double) n).isCloseTo(0.30, org.assertj.core.data.Offset.offset(0.01));
        assertThat(counts.get("A") / (double) n).isCloseTo(0.12, org.assertj.core.data.Offset.offset(0.01));
        assertThat(counts.get("S") / (double) n).isCloseTo(0.03, org.assertj.core.data.Offset.offset(0.005));
        assertThat(PetEngine.draw(new Random(7))).isEqualTo(PetEngine.draw(new Random(7)));
    }

    @Test
    void hungerTakesTwentyADayWithOpenWorkAndCountsTheDaysAtZero() {
        assertThat(PetEngine.hunger(70, 0, 1)).isEqualTo(new Hunger(50, 0));
        assertThat(PetEngine.hunger(30, 0, 2)).isEqualTo(new Hunger(0, 1));
        assertThat(PetEngine.hunger(0, 1, 2)).isEqualTo(new Hunger(0, 3));
        assertThat(PetEngine.hunger(40, 2, 0)).isEqualTo(new Hunger(40, 2));
    }

    @Test
    void stagesAndBonus() {
        assertThat(List.of(0, 199, 200, 599, 600, 1400, 2800, 4999, 5000, 9000).stream().map(PetEngine::stage).toList())
                .containsExactly(1, 1, 2, 2, 3, 4, 5, 5, 6, 6);
        assertThat(PetEngine.bonusPct(hatched(5000, false, 100))).isEqualTo(15);
        assertThat(PetEngine.bonusPct(hatched(5000, true, 100))).isZero();
        assertThat(PetEngine.bonusPct(hatched(5000, false, 20))).isZero();
        assertThat(PetEngine.bonusPct(egg(29))).isZero();
    }

    @Test
    void theRankAddsThePetBonusOnlyToPositiveDeltas() {
        RankEngine.State ranked = RankEngine.State.of("bac", 3, 10);
        List<RankEngine.Reason> reasons = new ArrayList<>();
        RankEngine.apply(ranked, RankEngine.Event.submit("a", T0, 10, false, false).withBonus(10), new HashSet<>(), new java.util.HashMap<>(), 1, reasons);
        assertThat(reasons).containsExactly(new RankEngine.Reason("ACCURACY", 50), new RankEngine.Reason("ON_TIME", 10),
                new RankEngine.Reason("PET_BONUS", 6));

        reasons.clear();
        RankEngine.apply(ranked, RankEngine.Event.submit("b", RankEngine.PENALTY_START, 1, true, true).withBonus(10), new HashSet<>(), new java.util.HashMap<>(), 1, reasons);
        assertThat(reasons).extracting(RankEngine.Reason::reason).doesNotContain("PET_BONUS");

        reasons.clear();
        RankEngine.apply(RankEngine.fresh(), RankEngine.Event.submit("c", T0, 10, false, false).withBonus(15), new HashSet<>(), new java.util.HashMap<>(), 1, reasons);
        assertThat(reasons).containsExactly(new RankEngine.Reason("ACCURACY", 50), new RankEngine.Reason("ON_TIME", 10),
                new RankEngine.Reason("PET_BONUS", 9));
    }
}
