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
        return new State(warmth, PetEngine.STARTER_NEED, null, 0, 0, false, 100, 0, null);
    }

    private static State hatched(int growth, boolean sad, int fullness) {
        return new State(PetEngine.STARTER_NEED, PetEngine.STARTER_NEED, T0, growth, 0, sad, fullness, 0, null);
    }

    @Test
    void everyHandInWarmsTheEggOneDegreeAndMissedTakesNothingBack() {
        Result result = PetEngine.run(egg(16), List.of(
                Event.submit("a1", at(1), 6.5, false, false, 6),
                Event.submit("a2", at(2), 9.0, false, true, 9),
                Event.submit("a3", at(3), 8.0, false, false, 8),
                Event.submit("a4", at(4), 8.1, true, false, 8),
                Event.missed("a5", at(5))), Set.of());
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(1, 1, 1, 1, 0);
        assertThat(result.rows()).extracting(Row::seedsDelta).containsExactly(1, 3, 2, 0, 0);
        assertThat(result.state().warmth()).isEqualTo(20);
        assertThat(result.state().hatchedAt()).isEqualTo(at(4));
        assertThat(result.state().streak()).isEqualTo(1);
        assertThat(PetEngine.run(PetEngine.fresh(), List.of(Event.missed("m", at(1)), Event.submit("zero", at(2), 0, false, false, 0)), Set.of()).rows())
                .extracting(Row::warmthDelta).containsExactly(0, 0);
    }

    @Test
    void theFirstHandInOfTheNextDayKeepsTheStreakWhichWarmsOneDegreeMore() {
        Result result = PetEngine.run(egg(0), List.of(
                Event.submit("a", at(0), 9, false, false, 9),
                Event.submit("b", at(24), 9, false, false, 9),
                Event.submit("c", at(25), 9, false, false, 9)), Set.of());
        assertThat(result.rows()).extracting(r -> r.event().kind()).containsExactly("SUBMIT", "SUBMIT", "STREAK", "SUBMIT");
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(1, 1, 1, 1);
        assertThat(result.rows().get(2).streak()).isEqualTo(2);
        assertThat(result.state()).extracting(State::warmth, State::streak, State::streakDay).containsExactly(4, 2, D0.plusDays(1));
    }

    @Test
    void aDayWithOpenWorkAndNoHandInBreaksTheStreakButADayWithoutWorkDoesNot() {
        State onStreak = new State(5, PetEngine.STARTER_NEED, null, 0, 0, false, 100, 4, D0);
        Result kept = PetEngine.run(onStreak, List.of(Event.submit("a", at(48), 9, false, false, 9)), Set.of());
        assertThat(kept.state().streak()).isEqualTo(5);
        assertThat(kept.state().warmth()).isEqualTo(7);

        Result broken = PetEngine.run(onStreak, List.of(Event.submit("a", at(48), 9, false, false, 9)), Set.of(D0.plusDays(1)));
        assertThat(broken.rows()).hasSize(1);
        assertThat(broken.state()).extracting(State::warmth, State::streak).containsExactly(6, 1);
    }

    @Test
    void anEggAlreadyPastHatchHatchesOnTheNextHandInWhateverItsScore() {
        Result result = PetEngine.run(egg(PetEngine.STARTER_NEED + 15), List.of(Event.submit("h", at(1), 3, false, false, 3)), Set.of());
        assertThat(result.rows().get(0).warmthDelta()).isZero();
        assertThat(result.state().hatchedAt()).isEqualTo(at(1));
        assertThat(result.state().warmth()).isEqualTo(PetEngine.STARTER_NEED + 15);
    }

    @Test
    void theHatchingHandInHatchesThenHandInsGrowByTwiceTheirScoreWithTheStageBonus() {
        Result result = PetEngine.run(egg(PetEngine.STARTER_NEED - 1), List.of(
                Event.submit("h", at(1), 10, false, false, 10),
                Event.submit("g", at(2), 10, false, true, 10),
                Event.submit("k", at(26), 7.25, false, false, 7)), Set.of());
        assertThat(result.rows().get(0)).extracting(Row::warmthDelta, Row::growthDelta, Row::bonusPct).containsExactly(1, 0, 0);
        assertThat(result.rows().get(1)).extracting(Row::growthDelta, Row::bonusPct).containsExactly(20, 3);
        // k is the next day's first hand-in: 7.25 x 2 rounds to 15 (14.5 rounds up), and its STREAK row adds nothing.
        assertThat(result.rows().subList(2, 4)).extracting(Row::growthDelta).containsExactly(15, 0);
        assertThat(result.state().growth()).isEqualTo(35);
        assertThat(result.state().hatchedAt()).isEqualTo(at(1));
        assertThat(result.state().fullness()).isEqualTo(100);
        assertThat(result.state().warmth()).isEqualTo(PetEngine.STARTER_NEED);
    }

    @Test
    void missedMakesTheHatchedPetSadUntilTheNextHandInWhichGetsNoBonusAndTakesNoFullness() {
        State pet = hatched(50, false, 100);
        Result result = PetEngine.run(pet, List.of(
                Event.missed("m", at(1)),
                Event.submit("x", at(2), 9, false, false, 9),
                Event.submit("y", at(3), 9, false, false, 9)), Set.of());
        assertThat(result.rows()).extracting(Row::bonusPct).containsExactly(0, 0, 5);
        assertThat(result.rows()).extracting(Row::growthDelta).containsExactly(0, 18, 18);
        assertThat(result.state().sad()).isFalse();
        assertThat(result.state().fullness()).isEqualTo(100);
        assertThat(PetEngine.run(pet, List.of(Event.missed("m", at(1))), Set.of()).state().sad()).isTrue();
    }

    @Test
    void selfStudyWarmsTheEggAndGrowsAHatchedPetUpToTheDailyCapWithoutCheeringIt() {
        Result result = PetEngine.run(egg(18), List.of(Event.practice("t1", at(0), 12), Event.practice("t2", at(1), 25)), Set.of());
        assertThat(result.rows()).extracting(Row::warmthDelta).containsExactly(1, 1);
        assertThat(result.state()).extracting(State::hatchedAt, State::streak, State::seeds).containsExactly(at(1), 0, 0);

        Result later = PetEngine.run(hatched(200, true, 100), List.of(Event.practice("t3", at(2), 9)), Set.of());
        assertThat(later.rows()).singleElement().extracting(Row::warmthDelta, Row::growthDelta).containsExactly(0, 9);
        assertThat(later.state().sad()).isTrue();
        // 10 EXP a local day, what earlier calls gave that day included; the next day starts again.
        List<Event> runs = List.of(Event.practice("a", at(2), 4), Event.practice("b", at(3), 9), Event.practice("c", at(26), 30));
        assertThat(PetEngine.run(hatched(200, false, 100), runs, Set.of(), java.util.Map.of(PetEngine.day(at(2)), 3)).rows())
                .extracting(Row::growthDelta).containsExactly(4, 3, 10);
    }

    @Test
    void answersPourThroughTheEggsInOrderAndTheRestIsBankedUpToTheCap() {
        // The first egg 28/30 takes 2, the second 0/45 takes 45, 13 are banked; no egg is left to incubate.
        PetEngine.Fill fill = PetEngine.fill(List.of(28, 0), List.of(30, 45), 60);
        assertThat(fill.warmth()).containsExactly(30, 45);
        assertThat(fill.incubating()).isEqualTo(-1);
        assertThat(fill.bank()).isEqualTo(13);
        PetEngine.Fill part = PetEngine.fill(List.of(30, 10), List.of(30, 45), 5);
        assertThat(part.warmth()).containsExactly(30, 15);
        assertThat(part.incubating()).isEqualTo(1);
        assertThat(part.bank()).isZero();
        assertThat(PetEngine.fill(List.of(), List.of(), 250).bank()).isEqualTo(PetEngine.BANK_MAX);
    }

    @Test
    void aRarerEggNeedsMoreAnswers() {
        assertThat(java.util.Arrays.asList(null, "C", "B", "A", "S")).extracting(PetEngine::need).containsExactly(20, 20, 30, 40, 60);
        java.util.function.IntFunction<State> rare = warmth -> new State(warmth, PetEngine.need("B"), null, 0, 0, false, 100, 0, null);
        assertThat(PetEngine.run(rare.apply(28), List.of(Event.practice("t", at(0), 9)), Set.of()).state().hatched()).isFalse();
        assertThat(PetEngine.run(rare.apply(29), List.of(Event.practice("t", at(0), 9)), Set.of()).state().hatched()).isTrue();
    }

    @Test
    void aClimbingEggShowsOnlyTheStepItIsOnUntilTheRarityItHolds() {
        assertThat(java.util.stream.IntStream.of(0, 19, 20, 29, 30, 39, 40, 60).mapToObj(w -> PetEngine.shownRarity("S", w)))
                .containsExactly("C", "C", "B", "B", "A", "A", "S", "S");
        // It stops at its own rarity, where it hatches.
        assertThat(PetEngine.shownRarity("C", 20)).isEqualTo("C");
        assertThat(PetEngine.shownRarity("B", 30)).isEqualTo("B");
        assertThat(PetEngine.shownRarity("A", 40)).isEqualTo("A");
        // Before the first step every egg looks the same.
        assertThat(List.of("C", "B", "A", "S")).allMatch(rarity -> PetEngine.shownRarity(rarity, 19).equals("C"));
    }

    @Test
    void theRandomEggIsSixtyTwentyEightTenTwoAndHatchesASpeciesOfItsElementAndRarity() {
        assertThat(PetEngine.SPECIES).hasSize(32);
        assertThat(PetEngine.TIERS.get("A")).containsAll(PetEngine.STARTER);
        assertThat(PetEngine.ELEMENTS.keySet()).containsAll(PetEngine.SPECIES).containsAll(PetEngine.TET_SPECIES).hasSize(37);
        Map<String, Integer> counts = new java.util.HashMap<>();
        Set<String> hatched = new HashSet<>();
        Random random = new Random(42);
        int n = 100_000;
        for (int i = 0; i < n; i++) {
            PetEngine.Egg egg = PetEngine.randomEgg(PetEngine.TIERS, 1, Map.of(), random);
            String species = PetEngine.hatch(egg, random);
            assertThat(PetEngine.TIERS.get(egg.rarity())).contains(species);
            assertThat(PetEngine.ELEMENTS.get(species)).isEqualTo(egg.element());
            counts.merge(egg.rarity(), 1, Integer::sum);
            hatched.add(species);
        }
        assertThat(hatched).isEqualTo(PetEngine.SPECIES);
        assertThat(counts.get("C") / (double) n).isCloseTo(0.60, org.assertj.core.data.Offset.offset(0.01));
        assertThat(counts.get("B") / (double) n).isCloseTo(0.28, org.assertj.core.data.Offset.offset(0.01));
        assertThat(counts.get("A") / (double) n).isCloseTo(0.10, org.assertj.core.data.Offset.offset(0.01));
        assertThat(counts.get("S") / (double) n).isCloseTo(0.02, org.assertj.core.data.Offset.offset(0.005));
    }

    @Test
    void theTetEggHoldsOnlyTheTetSpeciesAndIsSoldOnItsDays() {
        Random random = new Random(42);
        Set<String> drawn = new HashSet<>();
        for (int i = 0; i < 5_000; i++) {
            PetEngine.Egg egg = PetEngine.randomEgg(PetEngine.TET, 1, Map.of(), random);
            assertThat(PetEngine.TET.get(egg.rarity())).contains(egg.species());
            drawn.add(egg.species());
        }
        assertThat(drawn).isEqualTo(PetEngine.TET_SPECIES).doesNotContainAnyElementsOf(PetEngine.SPECIES);
        assertThat(List.of("2027-01-17", "2027-01-18", "2027-02-14", "2027-02-15")).extracting(LocalDate::parse)
                .extracting(PetEngine::tetOnSale).containsExactly(false, true, true, false);
    }

    @Test
    void aLegendEventMultipliesTheLegendaryOddsAndTakesThePointsFromCommon() {
        assertThat(PetEngine.odds(1)).isEqualTo(Map.of("C", 6000, "B", 2800, "A", 1000, "S", 200));
        assertThat(PetEngine.odds(2)).isEqualTo(Map.of("C", 5800, "B", 2800, "A", 1000, "S", 400));
        assertThat(PetEngine.odds(3)).isEqualTo(Map.of("C", 5600, "B", 2800, "A", 1000, "S", 600));
        for (double m : List.of(1.0, 1.25, 2.0, 2.37, 3.0)) {
            assertThat(PetEngine.odds(m).values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(10_000);
        }
    }

    @Test
    void aSpeedEventWarmsMoreOnlyForFactsInsideItsWindowAndNeverChangesExp() {
        List<RankEngine.Boost> speed = List.of(new RankEngine.Boost(at(1), at(3), 2), new RankEngine.Boost(at(2), at(3), 1.5));
        List<Event> events = List.of(Event.practice("before", at(0), 3), Event.practice("start", at(1), 3),
                Event.submit("both", at(2), 5, false, false, 5), Event.practice("end", at(3), 3)).stream().map(e -> e.sped(speed)).toList();
        assertThat(PetEngine.run(egg(0), events, Set.of()).rows()).extracting(Row::warmthDelta).containsExactly(1, 2, 2, 1);
        assertThat(PetEngine.run(hatched(0, false, 100), events, Set.of()).rows()).extracting(Row::growthDelta).containsExactly(3, 3, 10, 3);
        // Rounded half up per fact.
        assertThat(Event.practice("half", at(0), 5).sped(List.of(new RankEngine.Boost(at(0), at(1), 1.5))).warmth()).isEqualTo(2);
    }

    @Test
    void aSpeciesEventRaisesEverySpeciesAmongItsWholeRarity() {
        Random random = new Random(7);
        int n = 40_000;
        PetEngine.TIERS.forEach((rarity, tier) -> tier.forEach(species -> {
            int drawn = 0;
            for (int i = 0; i < n; i++) {
                if (PetEngine.hatch(PetEngine.egg(PetEngine.TIERS, rarity, Map.of(species, 3.0), random), random).equals(species)) drawn++;
            }
            // 3 shares against 1 for each other species.
            assertThat(drawn / (double) n).as(species).isCloseTo(3.0 / (tier.size() + 2), org.assertj.core.data.Offset.offset(0.015));
        }));
    }

    @Test
    void anEggWithoutAStoredSpeciesDrawsOneOfItsElementAndRarity() {
        Random random = new Random(7);
        Set<String> drawn = new HashSet<>();
        for (int i = 0; i < 100; i++) drawn.add(PetEngine.hatch(new PetEngine.Egg("lua", "S"), random));
        assertThat(drawn).containsExactlyInAnyOrder("phuonghoang", "cuuvi");
    }

    @Test
    void theWeeklyEggKeepsItsElementFromMondayToSundayAndAlwaysHoldsASpecies() {
        LocalDate monday = LocalDate.parse("2026-12-14");
        assertThat(PetEngine.weeklyEgg(monday.plusDays(6))).isEqualTo(PetEngine.weeklyEgg(monday));
        assertThat(PetEngine.weeklyEgg(monday.plusDays(7)).element()).isNotEqualTo(PetEngine.weeklyEgg(monday).element());
        for (int week = 0; week < 4; week++) assertThat(PetEngine.hatch(PetEngine.weeklyEgg(monday.plusWeeks(week)), new Random(1))).isNotNull();
    }

    @Test
    void hungerTakesTwentyADayWithOpenWorkAndCountsTheDaysAtZero() {
        assertThat(PetEngine.hunger(70, 0, 1)).isEqualTo(new Hunger(50, 0));
        assertThat(PetEngine.hunger(30, 0, 2)).isEqualTo(new Hunger(0, 1));
        assertThat(PetEngine.hunger(0, 1, 2)).isEqualTo(new Hunger(0, 3));
        assertThat(PetEngine.hunger(40, 2, 0)).isEqualTo(new Hunger(40, 2));
    }

    @Test
    void aHandInSevenDaysAfterTheLastOneIsAComeback() {
        List<Event> events = List.of(Event.practice("p", at(1), 5), Event.submit("b", at(30), 9, false, false, 9), Event.submit("a", at(2), 9, false, false, 9));
        assertThat(PetEngine.comeback(D0.minusDays(7), events)).isEqualTo(at(2));
        assertThat(PetEngine.comeback(D0.minusDays(6), events)).isNull();
        assertThat(PetEngine.comeback(null, events)).isNull();
        assertThat(PetEngine.comeback(D0.minusDays(30), List.of(Event.practice("p", at(1), 5)))).isNull();
    }

    @Test
    void stagesAndBonus() {
        assertThat(List.of(0, 49, 50, 149, 150, 400, 900, 1799, 1800, 9000).stream().map(PetEngine::stage).toList())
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

    @Test
    void assignmentsAndSelfStudyShareThreeWarmPiecesADay() {
        Instant start = PetEngine.SHARED_CAP_START;
        List<Event> capped = PetEngine.capWarmth(List.of(
                Event.submit("a4", start.plusSeconds(400), 9, false, false, 9), // the fourth of the day
                Event.submit("a1", start, 9, false, false, 9),
                Event.submit("zero", start.plusSeconds(50), 0, false, false, 0), // nothing right: takes no place
                Event.practice("p2", start.plusSeconds(200), 5),
                Event.practice("p3", start.plusSeconds(300), 5),
                Event.submit("next", start.plusSeconds(86_400), 9, false, false, 9)));
        assertThat(capped).extracting(e -> e.assignmentId() + ":" + e.warmth())
                .containsExactly("a1:1", "zero:0", "p2:1", "p3:1", "a4:0", "next:1");
        assertThat(capped.get(4).score10()).isEqualTo(9); // only the warmth goes, the seeds and EXP stay
        Instant before = start.minusSeconds(3600);
        assertThat(PetEngine.capWarmth(java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> Event.submit("b" + i, before.plusSeconds(i), 9, false, false, 9)).toList()))
                .extracting(Event::warmth).containsOnly(1); // assignments had no cap before
    }
}
