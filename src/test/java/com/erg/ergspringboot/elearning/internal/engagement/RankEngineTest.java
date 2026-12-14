package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Change;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Reason;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The XP rules of the owner's spec (07/12/2026). */
class RankEngineTest {

    /** 08/12/2026 10:00 Vietnam time: after the ranking start. */
    private static final Instant T0 = Instant.parse("2026-12-08T03:00:00Z");

    @Test
    void firstHandInAddsAccuracySpeedAndOnTime() {
        Result result = RankEngine.run(State.of("bac", 2, 0), List.of(
                Event.submit("a1", at(0), 9, 0.9, Duration.ofMinutes(5), Duration.ofMinutes(20), false, false)));
        assertThat(result.changes().getFirst().reasons()).containsExactly(
                new Reason("ACCURACY", 45), new Reason("SPEED", 11), new Reason("ON_TIME", 10)); // 15 x (1 - 5/20) = 11.25
        assertThat(result.state().lp()).isEqualTo(66);

        assertThat(RankEngine.accuracyXp(0.55)).isEqualTo(28);
        assertThat(RankEngine.accuracyXp(0)).isZero();
        assertThat(RankEngine.accuracyXp(1)).isEqualTo(50);
        assertThat(LeaderboardXp.maxHandInXp(true)).isEqualTo(75);
        assertThat(LeaderboardXp.maxHandInXp(false)).isEqualTo(65);
        // Without a correct count the score ratio is the accuracy; no timing data, no speed bonus.
        assertThat(RankEngine.run(State.of("bac", 2, 0), List.of(submit("a1", 0, 5))).changes().getFirst().reasons())
                .containsExactly(new Reason("ACCURACY", 25), new Reason("ON_TIME", 10));
    }

    @Test
    void speedNeedsEightyPercentAndBeatingTheExpectedTime() {
        Duration tenMinutes = Duration.ofMinutes(10);
        assertThat(RankEngine.speedXp(0.79, Duration.ofMinutes(1), tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(0.8, Duration.ofMinutes(1), tenMinutes)).isEqualTo(14); // 15 x 0.9 = 13.5
        assertThat(RankEngine.speedXp(1, Duration.ZERO, tenMinutes)).isEqualTo(15);
        assertThat(RankEngine.speedXp(1, tenMinutes, tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(1, Duration.ofMinutes(12), tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(1, null, tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(1, Duration.ofMinutes(1), null)).isZero();

        assertThat(RankEngine.expectedTime(20, 30)).isEqualTo(Duration.ofMinutes(20));
        assertThat(RankEngine.expectedTime(null, 30)).isEqualTo(Duration.ofMinutes(30));
        assertThat(RankEngine.expectedTime(0, 5)).isEqualTo(Duration.ofMinutes(5));
        assertThat(RankEngine.expectedTime(null, null)).isNull();

        Result gated = RankEngine.run(State.of("bac", 2, 0), List.of(
                Event.submit("a1", at(0), 7.9, 0.79, Duration.ofMinutes(1), tenMinutes, false, false)));
        assertThat(gated.changes().getFirst().reasons()).containsExactly(new Reason("ACCURACY", 40), new Reason("ON_TIME", 10));
    }

    @Test
    void retryEarnsNinetyPercentOfANewHandInAndIsNotASeriesGame() {
        Event retry = Event.submit("a1", at(0), 9, 0.9, Duration.ofMinutes(5), Duration.ofMinutes(20), false, false)
                .withBonus(50).asRetry("x2");
        Result result = RankEngine.run(State.of("bac", 2, 0), List.of(retry));
        // As a first hand-in 45 + 11 + 10 = 66; a retry gets round(66 x 0.9) = 59 and no PET bonus.
        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.kind()).isEqualTo("REDO");
            assertThat(change.attemptId()).isEqualTo("x2");
            assertThat(change.reasons()).containsExactly(
                    new Reason("ACCURACY", 45), new Reason("SPEED", 11), new Reason("ON_TIME", 10), new Reason("REDO", -7));
            assertThat(change.delta()).isEqualTo(59);
        });
        assertThat(RankEngine.retryXp(75)).isEqualTo(68);

        // A late, rushed, low retry never takes XP away: 10 - 20 - 10 = -20 becomes 0.
        Result bad = RankEngine.run(State.of("bac", 2, 40), List.of(Event.submit("a1", at(0), 2, true, true).asRetry("x3")));
        assertThat(bad.changes().getFirst().delta()).isZero();
        assertThat(bad.state().lp()).isEqualTo(40);

        State inSeries = new State("bk", 1, 500, true, 1, 0, 0);
        assertThat(RankEngine.run(inSeries, List.of(Event.submit("a1", at(0), 10, false, false).asRetry("x2"))).state())
                .isEqualTo(inSeries);
    }

    @Test
    void noPlacementEveryoneStartsAtGoFour() {
        assertThat(RankEngine.fresh()).isEqualTo(State.of("go", 4, 0));
        assertThat(RankEngine.seasonStart(null)).isEqualTo(RankEngine.fresh());
        assertThat(RankEngine.seasonStart(State.of(null, null, 0))).isEqualTo(RankEngine.fresh());
        Result first = RankEngine.run(RankEngine.fresh(), List.of(submit("a1", 0, 10)));
        assertThat(first.state()).isEqualTo(State.of("go", 4, 60));
        assertThat(first.moves()).isEmpty();
    }

    @Test
    void divisionStepsWithinATierAreAutomatic() {
        Result step = RankEngine.run(State.of("bac", 3, 280), List.of(submit("a1", 0, 10))); // Bạc takes 300 XP a division
        assertThat(step.state()).isEqualTo(State.of("bac", 2, 40));
        assertThat(step.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("PROMOTED");
            assertThat(move.toDivision()).isEqualTo(2);
        });
        assertThat(RankEngine.run(State.of("bac", 2, 290), List.of(submit("a1", 0, 10))).state()).isEqualTo(State.of("bac", 1, 50));
        // From Bạch kim on, a full division I starts the series instead of a tier step.
        Result series = RankEngine.run(State.of("bk", 1, 470), List.of(submit("a1", 0, 10)));
        assertThat(series.state()).isEqualTo(new State("bk", 1, 500, true, 0, 0, 0));
        assertThat(series.state().seriesGamesLeft()).isEqualTo(3);
        assertThat(series.moves()).isEmpty();
        assertThat(RankEngine.run(State.of("kc", 1, 590), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("kc", 1, 600, true, 0, 0, 0));
        assertThat(RankEngine.run(State.of("ct", null, 400), List.of(submit("a1", 0, 10))).state().lp()).isEqualTo(460); // no cap
    }

    @Test
    void belowBachKimAFullDivisionOnePromotesAtOnce() {
        Result result = RankEngine.run(State.of("bac", 1, 270), List.of(submit("a1", 0, 10)));
        assertThat(result.state()).isEqualTo(new State("vang", 4, 30, false, 0, 0, RankEngine.SHIELD_GAMES)); // the 30 left over stays
        assertThat(result.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("PROMOTED");
            assertThat(move.fromKey()).isEqualTo("bac");
            assertThat(move.toKey()).isEqualTo("vang");
            assertThat(move.toDivision()).isEqualTo(4);
        });
        assertThat(RankEngine.run(State.of("go", 1, 90), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("sat", 4, 50, false, 0, 0, RankEngine.SHIELD_GAMES));
        // Vàng I goes straight to Bạch kim IV; one big gain can step several divisions.
        assertThat(RankEngine.run(State.of("vang", 1, 380), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("bk", 4, 40, false, 0, 0, RankEngine.SHIELD_GAMES));
        assertThat(RankEngine.run(State.of("go", 1, 350), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("sat", 2, 10, false, 0, 0, RankEngine.SHIELD_GAMES)); // 410 - 100 - 150 - 150
    }

    @Test
    void wonSeriesPromotesToDivisionFourOfTheNextTier() {
        Result result = RankEngine.run(new State("bk", 1, 500, true, 0, 0, 0),
                List.of(submit("a1", 0, 9), submit("a2", 1, 5), submit("a3", 2, 8)));
        assertThat(result.changes()).extracting(Change::lpAfter).containsExactly(500, 500, 0); // capped at a full division during the series
        assertThat(result.changes()).extracting(Change::tier).containsExactly("bk", "bk", "kc");
        assertThat(result.state()).isEqualTo(new State("kc", 4, 0, false, 0, 0, RankEngine.SHIELD_GAMES));
        assertThat(result.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("PROMOTED");
            assertThat(move.changeIndex()).isEqualTo(2);
        });
        assertThat(RankEngine.run(new State("kc", 1, 100, true, 1, 0, 0), List.of(submit("a1", 0, 10))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("ct", null, 0);
    }

    @Test
    void lostSeriesFallsBackToDivisionOneWithHalfADivision() {
        Result result = RankEngine.run(new State("bk", 1, 500, true, 0, 0, 0),
                List.of(submit("a1", 0, 9), submit("a2", 1, 5), Event.missed("a3", at(2))));
        assertThat(result.state()).isEqualTo(State.of("bk", 1, 250));
        assertThat(result.moves()).isEmpty();
    }

    @Test
    void penaltiesAndTheirCombinations() {
        Result bad = RankEngine.run(State.of("bac", 2, 50), List.of(Event.submit("a1", at(0), 5, true, true)));
        assertThat(bad.changes().getFirst().reasons()).containsExactly(
                new Reason("ACCURACY", 25), new Reason("LATE", -20), new Reason("RUSHED", -10));
        assertThat(bad.state().lp()).isEqualTo(45);
        Result rushedButGood = RankEngine.run(State.of("bac", 2, 0), List.of(Event.submit("a1", at(0), 8, false, true)));
        assertThat(rushedButGood.changes().getFirst().reasons()).containsExactly(new Reason("ACCURACY", 40), new Reason("ON_TIME", 10));
        assertThat(RankEngine.run(State.of("bac", 2, 60), List.of(Event.missed("a1", at(0)))).state().lp()).isEqualTo(10);
    }

    @Test
    void handInAfterMissedCountsOnlyItsHandInXp() {
        State start = State.of("bac", 2, 60);
        // Same time: MISSED sorts first.
        Result result = RankEngine.run(start, List.of(Event.submit("a1", at(0), 10, true, false), Event.missed("a1", at(0))));
        assertThat(result.changes()).extracting(Change::kind).containsExactly("MISSED", "SUBMIT");
        assertThat(result.changes()).extracting(Change::delta).containsExactly(-50, 50);
        assertThat(result.changes().get(1).reasons()).containsExactly(new Reason("ACCURACY", 50));
        // A MISSED already in the ledger has the same effect.
        Result later = RankEngine.run(start, Set.of("a1"), List.of(Event.submit("a1", at(1), 5, true, true)));
        assertThat(later.changes().getFirst().reasons()).containsExactly(new Reason("ACCURACY", 25));
    }

    @Test
    void demotionGivesThreeQuartersOfADivisionAndGoFourIsTheFloor() {
        assertThat(RankEngine.divisionXp("go")).isEqualTo(100);
        assertThat(RankEngine.divisionXp("kc")).isEqualTo(600);
        assertThat(RankEngine.run(State.of("bac", 2, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("bac", 3, 225));
        assertThat(RankEngine.run(State.of("bac", 4, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("dong", 1, 150));
        assertThat(RankEngine.run(State.of("ct", null, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("kc", 1, 450));
        assertThat(RankEngine.run(State.of("go", 4, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("go", 4, 0));
        assertThat(RankEngine.run(State.of("go", 4, 0), List.of(Event.submit("a1", at(0), 0, true, false))).state().lp()).isZero();
    }

    @Test
    void theShieldHoldsTheNewTierForThreeGames() {
        State promoted = new State("vang", 4, 0, false, 0, 0, RankEngine.SHIELD_GAMES);
        List<Event> misses = new ArrayList<>();
        for (int i = 1; i <= 4; i++) misses.add(Event.missed("m" + i, at(i)));
        Result result = RankEngine.run(promoted, misses);
        assertThat(result.changes()).extracting(Change::tier).containsExactly("vang", "vang", "vang", "bac");
        assertThat(result.changes()).extracting(Change::lpAfter).containsExactly(0, 0, 0, 225);
    }

    @Test
    void nothingBeforeTheRankingStartCounts() {
        assertThat(RankEngine.RANK_START).isEqualTo(Instant.parse("2026-08-31T17:00:00Z")); // 01/09/2026 00:00 Vietnam time
        assertThat(RankEngine.PENALTY_START).isEqualTo(Instant.parse("2026-12-06T17:00:00Z")); // 07/12/2026 00:00 Vietnam time
        Result result = RankEngine.run(RankEngine.fresh(), List.of(
                Event.submit("old", RankEngine.RANK_START.minusSeconds(1), 10, false, false),
                Event.missed("oldMissed", Instant.parse("2026-11-20T03:00:00Z")),
                Event.submit("new", RankEngine.RANK_START, 10, false, false)));
        assertThat(result.changes()).extracting(Change::assignmentId).containsExactly("new");
        assertThat(Season.at(T0).countedFrom().toInstant()).isEqualTo(RankEngine.RANK_START);
        Season next = Season.at(Instant.parse("2027-10-01T00:00:00Z"));
        assertThat(next.countedFrom()).isEqualTo(next.start());
    }

    @Test
    void beforeThePenaltyStartXpIsOnlyAdded() {
        Instant before = RankEngine.PENALTY_START.minusSeconds(3600);
        Result early = RankEngine.run(RankEngine.fresh(), List.of(
                Event.submit("lateRushed", before, 4, true, true),
                Event.missed("missed", before)));
        assertThat(early.changes()).extracting(Change::assignmentId).containsExactly("lateRushed");
        assertThat(early.changes().get(0).reasons()).extracting(Reason::reason).containsExactly("ACCURACY");
        assertThat(early.state().lp()).isEqualTo(20);

        Result after = RankEngine.run(RankEngine.fresh(), List.of(Event.submit("lateRushed", RankEngine.PENALTY_START, 4, true, true)));
        assertThat(after.changes().get(0).reasons()).extracting(Reason::reason).containsExactly("ACCURACY", "LATE", "RUSHED");
    }

    @Test
    void aRedoEarnsNinetyPercentOfTheGapAboveWhatTheAssignmentEarnedBUG105() {
        // 7/10 fast and on time: 35 + 0 (speed needs 80%) + 10 = 45; a perfect redo would be 50 + 15 + 10 = 75 alone.
        Instant after = RankEngine.REDO_GAP_START;
        Event first = Event.submit("a1", after, 7, 0.7, Duration.ofMinutes(1), Duration.ofMinutes(20), false, false);
        Event redo = Event.submit("a1", after.plusSeconds(3600), 10, 1.0, Duration.ZERO, Duration.ofMinutes(20), false, false).asRetry("x2");
        Result result = RankEngine.run(RankEngine.fresh(), List.of(first, redo));
        int total = result.changes().stream().mapToInt(Change::delta).sum();
        assertThat(result.changes().get(1).delta()).isEqualTo(RankEngine.retryXp(75 - result.changes().get(0).delta()));
        assertThat(total).isLessThanOrEqualTo(75);

        // 70 already in the ledger (a later append), then a perfect redo: 90% of the 5 left, so 70 + 5 = 75 at most.
        Result later = RankEngine.run(RankEngine.fresh(), Set.of(), Map.of(), Map.of("a1", 70), List.of(redo));
        assertThat(later.changes()).singleElement().extracting(Change::delta).isEqualTo(5);
        assertThat(70 + later.changes().get(0).delta()).isLessThanOrEqualTo(75);
        // A redo below what was earned gives 0, never negative.
        assertThat(RankEngine.run(RankEngine.fresh(), Set.of(), Map.of(), Map.of("a1", 80), List.of(redo)).changes().get(0).delta()).isZero();
    }

    @Test
    void replayIsIdempotent() {
        State start = RankEngine.fresh();
        List<Event> events = List.of(submit("a1", 0, 6), Event.submit("a1", at(2), 8, false, false).asRetry("x2"),
                Event.submit("a1", at(3), 10, false, false).asRetry("x3"), Event.missed("a2", at(3)), submit("a3", 4, 10));
        Result first = RankEngine.run(start, events);
        assertThat(first.changes()).extracting(Change::kind).containsExactly("SUBMIT", "REDO", "REDO", "MISSED", "SUBMIT");
        assertThat(RankEngine.run(start, events)).isEqualTo(first);
        assertThat(RankEngine.run(start, List.of(events.get(4), events.get(2), events.get(1), events.get(0), events.get(3))))
                .isEqualTo(first);

        // A second append filters what the ledger already holds (StudentRankService.append) and writes nothing new.
        Set<String> written = first.changes().stream()
                .map(c -> c.assignmentId() + "|" + c.kind() + (c.attemptId() == null ? "" : "|" + c.attemptId())).collect(Collectors.toSet());
        List<Event> unwritten = events.stream().filter(e -> !written.contains(StudentRankService.factKey(e))
                && ("REDO".equals(e.kind()) || !written.contains(e.assignmentId() + "|SUBMIT"))).toList();
        Result again = RankEngine.run(first.state(), unwritten);
        assertThat(again.changes()).isEmpty();
        assertThat(again.state()).isEqualTo(first.state());
        // Ledger ids are stable per fact, so even a rewrite hits the same rows; each retry attempt has its own.
        assertThat(StudentRankService.id("t", "s", "k", "a1", "REDO", "x2")).isEqualTo(StudentRankService.id("t", "s", "k", "a1", "REDO", "x2"))
                .isNotEqualTo(StudentRankService.id("t", "s", "k", "a1", "REDO", "x3"))
                .isNotEqualTo(StudentRankService.id("t", "s", "k", "a1", "SUBMIT"));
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
    void seasonsFollowTheSchoolYearAndResetSoftly() {
        Season year = Season.at(Instant.parse("2026-10-01T03:00:00Z"));
        assertThat(year.key()).isEqualTo("2026-2027");
        assertThat(year.label()).isEqualTo("Mùa 2026–2027");
        assertThat(year.startsOn()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(year.endsOn()).isEqualTo(LocalDate.of(2027, 8, 31));
        assertThat(Season.at(Instant.parse("2027-03-01T00:00:00Z"))).isEqualTo(year); // no reset at HK2
        Season next = Season.at(Instant.parse("2027-08-31T17:00:00Z")); // 01/09/2027 00:00 Vietnam time
        assertThat(next.key()).isEqualTo("2027-2028");
        assertThat(next.previous()).isEqualTo(year);

        assertThat(RankEngine.seasonStart(State.of("ct", null, 900))).isEqualTo(State.of("kc", 4, 0));
        assertThat(RankEngine.seasonStart(new State("bac", 1, 100, true, 1, 1, 0))).isEqualTo(State.of("dong", 4, 0));
        assertThat(RankEngine.seasonStart(State.of("go", 1, 50))).isEqualTo(State.of("go", 4, 0));
    }

    @Test
    void reasonsRoundTripThroughTheirText() {
        List<Reason> reasons = List.of(new Reason("ACCURACY", 25), new Reason("LATE", -20));
        assertThat(RankEngine.reasonsText(reasons)).isEqualTo("ACCURACY:25,LATE:-20");
        assertThat(RankEngine.parseReasons("ACCURACY:25,LATE:-20")).isEqualTo(reasons);
    }

    @Test
    void selfPracticeEarnsAnOnTimeHandInScaledByCorrectAnswersUpTo1000ADay() {
        assertThat(RankEngine.PRACTICE_DAILY_CAP).isEqualTo(1000); // every tier (BUG-035)
        // (accuracy 50 + on time 10 + speed) x correct / total; a part done before earns 90% of that.
        assertThat(RankEngine.practiceXp(Event.practice("p", at(0), 10, 10, null, false))).isEqualTo(60);
        assertThat(RankEngine.practiceXp(Event.practice("p", at(0), 7, 10, null, false))).isEqualTo(42);
        assertThat(RankEngine.practiceXp(Event.practice("p", at(0), 0, 10, null, false))).isZero();
        assertThat(RankEngine.practiceXp(Event.practice("p", at(0), 3, 0, null, false))).isZero();
        // 10 questions expect 10 minutes; done in 2: speed round(15 x 0.8) = 12.
        assertThat(RankEngine.practiceXp(Event.practice("p", at(0), 10, 10, Duration.ofMinutes(2), false))).isEqualTo(72);
        assertThat(RankEngine.practiceXp(Event.practice("p", at(0), 10, 10, null, true))).isEqualTo(54);

        // 08/12 10:00 and 11:00, then 09/12 00:00 (Vietnam time), with 950 already earned on 08/12: the first earns the 50 left,
        // the second nothing, the next day starts over.
        LocalDate day = at(0).atZone(LeaderboardXp.ZONE).toLocalDate();
        Result result = RankEngine.run(State.of("bac", 3, 0), Set.of(), java.util.Map.of(day, 950), List.of(
                Event.practice("p1", at(0), 10, 10, null, false), Event.practice("p2", at(1), 10, 10, null, false),
                Event.practice("p3", at(14), 10, 10, null, false)));
        assertThat(result.changes().stream().map(Change::delta)).containsExactly(50, 0, 60);
        assertThat(result.changes().getFirst().reasons()).containsExactly(new Reason("PRACTICE", 50));

        // Not a series game: wins and losses stay, XP stays capped at the division.
        State inSeries = new State("bk", 1, 500, true, 1, 0, 0);
        assertThat(RankEngine.run(inSeries, List.of(Event.practice("p1", at(0), 10, 10, null, false))).state()).isEqualTo(inSeries);
    }

    @Test
    void placementGamesSettleTheTierAfterAReset() {
        assertThat(RankEngine.placed(State.of("bac", 2, 0), 5)).isEqualTo(State.of("vang", 4, 0));
        assertThat(RankEngine.placed(State.of("bac", 2, 0), 4)).isEqualTo(State.of("bac", 2, 0));
        assertThat(RankEngine.placed(State.of("bac", 2, 0), 3)).isEqualTo(State.of("dong", 4, 0));
        assertThat(RankEngine.placed(State.of("bac", 2, 0), 2)).isEqualTo(State.of("dong", 4, 0));
        assertThat(RankEngine.placed(State.of("bac", 2, 0), 1)).isEqualTo(State.of("sat", 4, 0));
        assertThat(RankEngine.placed(State.of("go", 4, 0), 0)).isEqualTo(State.of("go", 4, 0));
        assertThat(RankEngine.placed(State.of("kc", 1, 0), 5)).isEqualTo(State.of("ct", null, 0));
        assertThat(RankEngine.seasonStart(State.of("bac", 2, 77), true)).isEqualTo(State.of("bac", 2, 0));

        List<Event> games = new ArrayList<>();
        for (int i = 0; i < 5; i++) games.add(submit("p" + i, i, i == 4 ? 5 : 9)); // 4 wins (>= 80%), 1 loss
        Result result = RankEngine.run(State.of("bac", 2, 0), new RankEngine.Placement(5, 0), List.of(), Set.of(), Map.of(), Map.of(),
                games);
        assertThat(result.changes()).allSatisfy(change -> assertThat(change.delta()).isZero());
        assertThat(result.changes().getFirst().reasons()).containsExactly(new Reason("PLACEMENT_WIN", 0));
        assertThat(result.changes().getLast().reasons()).containsExactly(new Reason("PLACEMENT_LOSS", 0), new Reason("PLACEMENT_DONE", 0));
        assertThat(result.state()).isEqualTo(State.of("bac", 2, 0));
        assertThat(result.placement()).isEqualTo(new RankEngine.Placement(0, 4));
        assertThat(result.moves()).isEmpty();

        // A drop after placement is never silent: the settling game carries PLACEMENT_DONE and a DEMOTED move points at it.
        List<Event> lost = new ArrayList<>();
        for (int i = 0; i < 5; i++) lost.add(submit("q" + i, i, 3));
        Result dropped = RankEngine.run(State.of("bac", 2, 0), new RankEngine.Placement(5, 0), List.of(), Set.of(), Map.of(), Map.of(), lost);
        assertThat(dropped.state()).isEqualTo(State.of("sat", 4, 0));
        assertThat(dropped.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("DEMOTED");
            assertThat(move.changeIndex()).isEqualTo(4);
        });
    }

    @Test
    void anAdminResetStartsASeasonKeyedByItsDay() {
        LocalDate reset = LocalDate.of(2027, 1, 20);
        Season before = Season.at(Instant.parse("2027-01-10T03:00:00Z"), List.of(reset));
        assertThat(before.key()).isEqualTo("2026-2027");
        assertThat(before.placement()).isFalse();
        assertThat(before.endsOn()).isEqualTo(LocalDate.of(2027, 1, 19));

        Season after = Season.at(Instant.parse("2027-02-01T03:00:00Z"), List.of(reset));
        assertThat(after.key()).isEqualTo("2027-01-20");
        assertThat(after.label()).isEqualTo("Mùa từ 20/01/2027");
        assertThat(after.placement()).isTrue();
        assertThat(after.startsOn()).isEqualTo(reset);
        assertThat(after.previous().key()).isEqualTo("2026-2027");
    }

    @Test
    void anEventMultipliesTheXpGained() {
        RankEngine.Boost boost = new RankEngine.Boost(at(-1), at(1), 2);
        assertThat(RankEngine.multiplier(List.of(boost), at(0))).isEqualTo(2);
        assertThat(RankEngine.multiplier(List.of(boost), at(1))).isEqualTo(1);

        Result result = RankEngine.run(State.of("bac", 2, 0), RankEngine.Placement.NONE, List.of(boost), Set.of(), Map.of(), Map.of(),
                List.of(submit("a1", 0, 5)));
        assertThat(result.changes().getFirst().reasons()).containsExactly(
                new Reason("ACCURACY", 25), new Reason("ON_TIME", 10), new Reason("EVENT_BONUS", 35));
        assertThat(result.state().lp()).isEqualTo(70);
    }

    @Test
    void aRedoBeforeTheGapRuleWentLiveKeepsTheOldRuleSoNobodyLosesARank() {
        // 70 already earned; a perfect redo (75) before 20:45 14/12/2026 still earns 90% of the whole hand-in, 68, not 5.
        Event redo = Event.submit("a1", RankEngine.REDO_GAP_START.minusSeconds(60), 10, 1.0, Duration.ZERO, Duration.ofMinutes(20),
                false, false).asRetry("x2");
        Result result = RankEngine.run(RankEngine.fresh(), Set.of(), Map.of(), Map.of("a1", 70), List.of(redo));
        assertThat(result.changes()).singleElement().extracting(Change::delta).isEqualTo(RankEngine.retryXp(75));
    }

    private static Event submit(String assignmentId, int hour, double score10) {
        return Event.submit(assignmentId, at(hour), score10, false, false);
    }

    private static Instant at(int hour) {
        return T0.plusSeconds(hour * 3600L);
    }
}
