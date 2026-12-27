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

/** The XP rules of the owner's spec (16/12/2026, V2); the V1 tests pin the rules of hand-ins before 17/12/2026. */
class RankEngineTest {

    /** 18/12/2026 10:00 Vietnam time: after V2_START. */
    private static final Instant T0 = Instant.parse("2026-12-18T03:00:00Z");
    private static final RankEngine.Rules V1 = RankEngine.Rules.V1;
    private static final RankEngine.Rules V2 = RankEngine.Rules.V2;

    @Test
    void firstHandInAddsAccuracySpeedAndOnTime() {
        Result result = RankEngine.run(State.of("bac", 2, 0), List.of(
                Event.submit("a1", at(0), 9, 0.9, Duration.ofMinutes(5), Duration.ofMinutes(20), false, false)));
        assertThat(result.changes().getFirst().reasons()).containsExactly(
                new Reason("ACCURACY", 90), new Reason("SPEED", 23), new Reason("ON_TIME", 20), // 30 x (1 - 5/20) = 22.5
                new Reason("TIER_BONUS", 47)); // Bạc: 133 x 35%
        assertThat(result.state().lp()).isEqualTo(180);

        assertThat(RankEngine.accuracyXp(50, 0.55)).isEqualTo(28);
        assertThat(RankEngine.accuracyXp(100, 0)).isZero();
        assertThat(RankEngine.accuracyXp(100, 1)).isEqualTo(100);
        // Without a correct count the score ratio is the accuracy; no timing data, no speed bonus.
        assertThat(RankEngine.run(State.of("bac", 2, 0), List.of(submit("a1", 0, 5))).changes().getFirst().reasons())
                .containsExactly(new Reason("ACCURACY", 50), new Reason("ON_TIME", 20), new Reason("TIER_BONUS", 25));
    }

    @Test
    void v3PaysTheTopicShareOnceThenOnlyTheGainAndOneMoreFullAtTheFirstHundredPercent() {
        Instant v3 = Instant.parse("2026-12-22T03:00:00Z");
        // A 209-question topic of an 836-question Module: a quarter of 1500 XP.
        int topic = RankTopicXp.topicXp(209, 836);
        assertThat(topic).isEqualTo(375);
        assertThat(RankTopicXp.topicXp(null, 836)).isZero();
        assertThat(RankTopicXp.topicXp(10, 0)).isZero();

        // First hand-in at 60%: the topic share of the accuracy, plus the first-hand-in bonuses, no tier multiplier.
        Event first = Event.submit("a1", v3, 6, 0.6, null, null, false, false).withTopic(topic, 0);
        assertThat(RankEngine.run(State.of("bk", 2, 0), List.of(first)).changes().getFirst().reasons())
                .containsExactly(new Reason("ACCURACY", 225), new Reason("ON_TIME", 20));
        // Redo at 80%: only the 20% gained; again at 80%: nothing; at 100%: the 20% gained plus one full topic.
        Event redo = Event.submit("a1", v3.plusSeconds(60), 8, 0.8, null, null, false, false);
        assertThat(RankTopicXp.topicGain(redo.asRetry("x2", 2, true).withTopic(topic, 0.6))).isEqualTo(75);
        assertThat(RankTopicXp.topicGain(redo.asRetry("x3", 3, true).withTopic(topic, 0.8))).isZero();
        Event full = Event.submit("a1", v3.plusSeconds(120), 10, 1, null, null, false, false).asRetry("x4", 4, true);
        assertThat(RankTopicXp.topicGain(full.withTopic(topic, 0.8))).isEqualTo(75 + 375);
        // After a 100% nothing more.
        assertThat(RankTopicXp.topicGain(full.withTopic(topic, 1))).isZero();
        // Tự ôn: the same, with the best of the week (the query resets it each week).
        Event practice = Event.practice("p1", v3, 10, 10, null, 1, true).withTopic(topic, 0);
        assertThat(RankEngine.run(State.of("bk", 2, 0), List.of(practice)).changes().getFirst().reasons())
                .containsExactly(new Reason("PRACTICE", 750));
        // An unknown topic falls back to a small fixed share.
        assertThat(RankTopicXp.topicGain(Event.practice("p2", v3, 5, 10, null, 1, true))).isEqualTo(50);
    }

    @Test
    void speedNeedsEightyPercentAndBeatingTheExpectedTime() {
        Duration tenMinutes = Duration.ofMinutes(10);
        assertThat(RankEngine.speedXp(15, 0.79, Duration.ofMinutes(1), tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(15, 0.8, Duration.ofMinutes(1), tenMinutes)).isEqualTo(14); // 15 x 0.9 = 13.5
        assertThat(RankEngine.speedXp(15, 1, Duration.ZERO, tenMinutes)).isEqualTo(15);
        assertThat(RankEngine.speedXp(15, 1, tenMinutes, tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(15, 1, Duration.ofMinutes(12), tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(15, 1, null, tenMinutes)).isZero();
        assertThat(RankEngine.speedXp(15, 1, Duration.ofMinutes(1), null)).isZero();

        assertThat(RankEngine.expectedTime(20, 30)).isEqualTo(Duration.ofMinutes(20));
        assertThat(RankEngine.expectedTime(null, 30)).isEqualTo(Duration.ofMinutes(30));
        assertThat(RankEngine.expectedTime(0, 5)).isEqualTo(Duration.ofMinutes(5));
        assertThat(RankEngine.expectedTime(null, null)).isNull();

        Result gated = RankEngine.run(State.of("bac", 2, 0), List.of(
                Event.submit("a1", at(0), 7.9, 0.79, Duration.ofMinutes(1), tenMinutes, false, false)));
        assertThat(gated.changes().getFirst().reasons()).containsExactly(new Reason("ACCURACY", 79), new Reason("ON_TIME", 20),
                new Reason("TIER_BONUS", 35));
    }

    @Test
    void aRetryEarnsItsShareOfANewHandInAndIsNotASeriesGame() {
        Event retry = Event.submit("a1", at(0), 9, 0.9, Duration.ofMinutes(5), Duration.ofMinutes(20), false, false)
                .withBonus(50).asRetry("x2", 2, true);
        Result result = RankEngine.run(State.of("bac", 2, 0), List.of(retry));
        // As a first hand-in 90 + 23 + 20 = 133; the second run gets round(133 x 0.8) = 106, no PET bonus, then Bạc's 35%.
        assertThat(result.changes()).singleElement().satisfies(change -> {
            assertThat(change.kind()).isEqualTo("REDO");
            assertThat(change.attemptId()).isEqualTo("x2");
            assertThat(change.reasons()).containsExactly(
                    new Reason("ACCURACY", 90), new Reason("SPEED", 23), new Reason("ON_TIME", 20), new Reason("REDO", -27),
                    new Reason("TIER_BONUS", 37));
            assertThat(change.delta()).isEqualTo(143);
            assertThat(change.run()).isEqualTo(2);
            assertThat(change.fromTier()).isEqualTo("bac");
        });
        assertThat(List.of(RankTopicXp.retryXp(V2, 150, 1), RankTopicXp.retryXp(V2, 150, 2), RankTopicXp.retryXp(V2, 150, 3), RankTopicXp.retryXp(V2, 150, 9)))
                .containsExactly(150, 120, 105, 105);

        // A late, rushed, low retry never takes XP away: 20 - 40 - 20 = -40 becomes 0.
        Result bad = RankEngine.run(State.of("bac", 2, 40), List.of(Event.submit("a1", at(0), 2, true, true).asRetry("x3", 3, true)));
        assertThat(bad.changes().getFirst().delta()).isZero();
        assertThat(bad.state().lp()).isEqualTo(40);

        State inSeries = new State("bk", 1, 1500, true, 1, 0, 0);
        assertThat(RankEngine.run(inSeries, List.of(Event.submit("a1", at(0), 10, false, false).asRetry("x2", 2, true))).state())
                .isEqualTo(inSeries);
    }

    @Test
    void noPlacementEveryoneStartsAtGoFour() {
        assertThat(RankEngine.fresh()).isEqualTo(State.of("go", 4, 0));
        assertThat(RankEngine.seasonStart(null)).isEqualTo(RankEngine.fresh());
        assertThat(RankEngine.seasonStart(State.of(null, null, 0))).isEqualTo(RankEngine.fresh());
        Result first = RankEngine.run(RankEngine.fresh(), List.of(submit("a1", 0, 10)));
        assertThat(first.state()).isEqualTo(State.of("go", 4, 120));
        assertThat(first.moves()).isEmpty();
    }

    @Test
    void divisionStepsWithinATierAreAutomatic() {
        Result step = RankEngine.run(State.of("bac", 3, 680), List.of(submit("a1", 0, 10))); // +162; Bạc takes 700 XP a division
        assertThat(step.state()).isEqualTo(State.of("bac", 2, 142));
        assertThat(step.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("PROMOTED");
            assertThat(move.toDivision()).isEqualTo(2);
        });
        assertThat(RankEngine.run(State.of("bac", 2, 690), List.of(submit("a1", 0, 10))).state()).isEqualTo(State.of("bac", 1, 152));
        // From Bạch kim on, a full division I starts the series instead of a tier step.
        Result series = RankEngine.run(State.of("bk", 1, 1400), List.of(submit("a1", 0, 10)));
        assertThat(series.state()).isEqualTo(new State("bk", 1, 1500, true, 0, 0, 0));
        assertThat(series.state().seriesGamesLeft(at(0))).isEqualTo(3);
        assertThat(series.moves()).isEmpty();
        assertThat(RankEngine.run(State.of("lb", 1, 2100), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("lb", 1, 2200, true, 0, 0, 0));
        assertThat(RankEngine.run(State.of("kc", 1, 2900), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("kc", 1, 3000, true, 0, 0, 0));
        assertThat(RankEngine.run(State.of("ct", null, 400), List.of(submit("a1", 0, 10))).state().lp()).isEqualTo(640); // no cap
    }

    @Test
    void belowBachKimAFullDivisionOnePromotesAtOnce() {
        Result result = RankEngine.run(State.of("bac", 1, 620), List.of(submit("a1", 0, 10)));
        assertThat(result.state()).isEqualTo(new State("vang", 4, 82, false, 0, 0, RankEngine.SHIELD_GAMES)); // the 82 left over stays
        assertThat(result.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("PROMOTED");
            assertThat(move.fromKey()).isEqualTo("bac");
            assertThat(move.toKey()).isEqualTo("vang");
            assertThat(move.toDivision()).isEqualTo(4);
        });
        assertThat(RankEngine.run(State.of("go", 1, 150), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("sat", 4, 70, false, 0, 0, RankEngine.SHIELD_GAMES));
        // Vàng I goes straight to Bạch kim IV; one big gain can step several divisions.
        assertThat(RankEngine.run(State.of("vang", 1, 900), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("bk", 4, 80, false, 0, 0, RankEngine.SHIELD_GAMES));
        assertThat(RankEngine.run(State.of("go", 1, 800), List.of(submit("a1", 0, 10))).state())
                .isEqualTo(new State("sat", 2, 120, false, 0, 0, RankEngine.SHIELD_GAMES)); // 920 - 200 - 300 - 300
    }

    @Test
    void wonSeriesPromotesToDivisionFourOfTheNextTier() {
        Result result = RankEngine.run(new State("bk", 1, 1500, true, 0, 0, 0),
                List.of(submit("a1", 0, 9), submit("a2", 1, 5), submit("a3", 2, 8)));
        assertThat(result.changes()).extracting(Change::lpAfter).containsExactly(1500, 1500, 0); // capped at a full division during the series
        assertThat(result.changes()).extracting(Change::tier).containsExactly("bk", "bk", "lb");
        assertThat(result.state()).isEqualTo(new State("lb", 4, 0, false, 0, 0, RankEngine.SHIELD_GAMES));
        assertThat(result.moves()).singleElement().satisfies(move -> {
            assertThat(move.kind()).isEqualTo("PROMOTED");
            assertThat(move.changeIndex()).isEqualTo(2);
        });
        assertThat(RankEngine.run(new State("lb", 1, 100, true, 1, 0, 0), List.of(submit("a1", 0, 10))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("kc", 4, 0);
        assertThat(RankEngine.run(new State("kc", 1, 100, true, 1, 0, 0), List.of(submit("a1", 0, 10))).state())
                .extracting(State::tier, State::division, State::lp).containsExactly("ct", null, 0);
    }

    @Test
    void lostSeriesFallsBackToDivisionOneWithHalfADivision() {
        Result result = RankEngine.run(new State("bk", 1, 1500, true, 0, 0, 0),
                List.of(submit("a1", 0, 9), submit("a2", 1, 5), Event.missed("a3", at(2))));
        assertThat(result.state()).isEqualTo(State.of("bk", 1, 750));
        assertThat(result.moves()).isEmpty();
    }

    @Test
    void penaltiesAndTheirCombinations() {
        Result bad = RankEngine.run(State.of("bac", 2, 50), List.of(Event.submit("a1", at(0), 5, true, true)));
        assertThat(bad.changes().getFirst().reasons()).containsExactly(
                new Reason("ACCURACY", 50), new Reason("LATE", -40), new Reason("RUSHED", -20),
                new Reason("TIER_BONUS", 18)); // only what was gained is multiplied, never a penalty
        assertThat(bad.state().lp()).isEqualTo(58);
        Result rushedButGood = RankEngine.run(State.of("bac", 2, 0), List.of(Event.submit("a1", at(0), 8, false, true)));
        assertThat(rushedButGood.changes().getFirst().reasons()).containsExactly(new Reason("ACCURACY", 80), new Reason("ON_TIME", 20),
                new Reason("TIER_BONUS", 35));
        assertThat(RankEngine.run(State.of("bac", 2, 160), List.of(Event.missed("a1", at(0)))).state().lp()).isEqualTo(60);
    }

    @Test
    void handInAfterMissedCountsOnlyItsHandInXp() {
        State start = State.of("bac", 2, 160);
        // Same time: MISSED sorts first.
        Result result = RankEngine.run(start, List.of(Event.submit("a1", at(0), 10, true, false), Event.missed("a1", at(0))));
        assertThat(result.changes()).extracting(Change::kind).containsExactly("MISSED", "SUBMIT");
        assertThat(result.changes()).extracting(Change::delta).containsExactly(-100, 135);
        assertThat(result.changes().get(1).reasons()).containsExactly(new Reason("ACCURACY", 100), new Reason("TIER_BONUS", 35));
        // A MISSED already in the ledger has the same effect.
        Result later = RankEngine.run(start, Set.of("a1"), List.of(Event.submit("a1", at(1), 5, true, true)));
        assertThat(later.changes().getFirst().reasons()).containsExactly(new Reason("ACCURACY", 50), new Reason("TIER_BONUS", 18));
    }

    @Test
    void demotionGivesThreeQuartersOfADivisionAndGoFourIsTheFloor() {
        assertThat(RankEngine.divisionXp("go")).isEqualTo(200);
        assertThat(RankEngine.LADDER).containsExactly("go", "sat", "dong", "bac", "vang", "bk", "lb", "kc", "ct");
        assertThat(RankEngine.divisionXp("lb")).isEqualTo(2200);
        assertThat(RankEngine.divisionXp("kc")).isEqualTo(3000);
        assertThat(RankEngine.run(State.of("bac", 2, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("bac", 3, 525));
        assertThat(RankEngine.run(State.of("bac", 4, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("dong", 1, 337));
        assertThat(RankEngine.run(State.of("ct", null, 10), List.of(Event.missed("a1", at(0)))).state()).isEqualTo(State.of("kc", 1, 2250));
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
        assertThat(result.changes()).extracting(Change::lpAfter).containsExactly(0, 0, 0, 525);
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
    void beforeV2ARedoThatBeatsTheBestEarnsNinetyPercentOfTheWholeHandIn() {
        // 7/10 fast and on time: 45; a perfect redo is 50 + 15 + 10 = 75 alone, so it earns 90% of 75 whatever was earned before.
        Event first = Event.submit("a1", RankEngine.PENALTY_START, 7, 0.7, Duration.ofMinutes(1), Duration.ofMinutes(20), false, false);
        Event redo = Event.submit("a1", RankEngine.PENALTY_START.plusSeconds(3600), 10, 1.0, Duration.ZERO, Duration.ofMinutes(20), false, false)
                .asRetry("x2", 2, true);
        assertThat(RankEngine.run(RankEngine.fresh(), List.of(first, redo)).changes().get(1).delta()).isEqualTo(68);
    }

    @Test
    void theNewRulesStartAtV2StartAndOldHandInsKeepTheirs() {
        assertThat(RankEngine.V2_START).isEqualTo(Instant.parse("2026-12-16T17:00:00Z")); // 17/12/2026 00:00 Vietnam time
        Result result = RankEngine.run(State.of("vang", 4, 0), List.of(
                Event.submit("old", RankEngine.V2_START.minusSeconds(1), 10, false, false),
                Event.submit("new", RankEngine.V2_START, 10, false, false)));
        assertThat(result.changes()).extracting(Change::delta).containsExactly(60, 180); // (100 + 20) x 1.5
    }

    @Test
    void aRetryThatDoesNotBeatTheBestIsListedWithZeroXpAndChangesNothing() {
        State shielded = new State("sat", 4, 30, false, 0, 0, 2);
        Result result = RankEngine.run(shielded, List.of(Event.submit("a1", at(0), 10, false, false).asRetry("x4", 4, false),
                Event.practice("p1", at(1), 10, 10, null, 3, false)));
        assertThat(result.changes()).allSatisfy(change -> assertThat(change.reasons()).containsExactly(new Reason("NOT_BETTER", 0)));
        assertThat(result.state()).isEqualTo(shielded);
    }

    @Test
    void replayIsIdempotent() {
        State start = RankEngine.fresh();
        List<Event> events = List.of(submit("a1", 0, 6), Event.submit("a1", at(2), 8, false, false).asRetry("x2", 2, true),
                Event.submit("a1", at(3), 10, false, false).asRetry("x3", 3, true), Event.missed("a2", at(3)), submit("a3", 4, 10));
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
        assertThat(RankTopicXp.PRACTICE_DAILY_CAP).isEqualTo(1000); // every tier (BUG-035)
        // (accuracy + on time + speed) x correct / total: what an assignment at full marks earns, by the share of correct answers.
        assertThat(RankTopicXp.practiceXp(V1, Event.practice("p", at(0), 7, 10, null, 1, true))).isEqualTo(42);
        assertThat(RankTopicXp.practiceXp(V2, Event.practice("p", at(0), 10, 10, null, 1, true))).isEqualTo(120);
        assertThat(RankTopicXp.practiceXp(V2, Event.practice("p", at(0), 7, 10, null, 1, true))).isEqualTo(84);
        assertThat(RankTopicXp.practiceXp(V2, Event.practice("p", at(0), 0, 10, null, 1, true))).isZero();
        assertThat(RankTopicXp.practiceXp(V2, Event.practice("p", at(0), 3, 0, null, 1, true))).isZero();
        // 10 questions expect 10 minutes; done in 2: speed round(30 x 0.8) = 24.
        assertThat(RankTopicXp.practiceXp(V2, Event.practice("p", at(0), 10, 10, Duration.ofMinutes(2), 1, true))).isEqualTo(144);

        // 100%, 80%, then 70% of the first run, however often it is done.
        assertThat(RankEngine.run(RankEngine.fresh(), List.of(
                Event.practice("p1", at(0), 10, 10, null, 1, true), Event.practice("p2", at(1), 10, 10, null, 2, true),
                Event.practice("p3", at(2), 10, 10, null, 3, true), Event.practice("p4", at(3), 10, 10, null, 4, true))).changes())
                .extracting(Change::delta).containsExactly(120, 96, 84, 84);

        // 18/12 10:00 and 11:00, then 19/12 00:00 (Vietnam time), with 950 already earned on 18/12: the first earns the 50 left,
        // the second nothing, the next day starts over.
        LocalDate day = at(0).atZone(LeaderboardXp.ZONE).toLocalDate();
        Result result = RankEngine.run(State.of("bac", 3, 0), Set.of(), Map.of(day, 950), List.of(
                Event.practice("p1", at(0), 10, 10, null, 1, true), Event.practice("p2", at(1), 10, 10, null, 1, true),
                Event.practice("p3", at(14), 10, 10, null, 1, true)));
        assertThat(result.changes().stream().map(Change::delta)).containsExactly(50, 0, 162);
        assertThat(result.changes().getFirst().reasons()).containsExactly(
                new Reason("PRACTICE", 120), new Reason("TIER_BONUS", 42), new Reason("DAILY_CAP", -112));

        // #272: the first self-study of a day is a series game: a win of 1-0 promotes, the day's second one is no game and XP stays capped.
        State inSeries = new State("bk", 1, 1500, true, 1, 0, 0);
        assertThat(RankEngine.run(inSeries, List.of(Event.practice("p1", at(0), 10, 10, null, 1, true))).state().tier()).isEqualTo("lb");
        assertThat(RankEngine.run(inSeries, Set.of(), Map.of(day, 10), List.of(Event.practice("p1", at(0), 10, 10, null, 1, true))).state())
                .isEqualTo(inSeries);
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
        Result result = RankEngine.run(State.of("bac", 2, 0), new RankEngine.Placement(5, 0), List.of(), Set.of(), Map.of(),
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
        Result dropped = RankEngine.run(State.of("bac", 2, 0), new RankEngine.Placement(5, 0), List.of(), Set.of(), Map.of(), lost);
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

        Result result = RankEngine.run(State.of("bac", 2, 0), RankEngine.Placement.NONE, List.of(boost), Set.of(), Map.of(),
                List.of(submit("a1", 0, 5)));
        assertThat(result.changes().getFirst().reasons()).containsExactly(
                new Reason("ACCURACY", 50), new Reason("ON_TIME", 20), new Reason("TIER_BONUS", 25), new Reason("EVENT_BONUS", 95));
        assertThat(result.state().lp()).isEqualTo(190);
    }

    private static Event submit(String assignmentId, int hour, double score10) {
        return Event.submit(assignmentId, at(hour), score10, false, false);
    }

    private static Instant at(int hour) {
        return T0.plusSeconds(hour * 3600L);
    }

    // ---- rank v4 (22/12/2026, #304-#305) ----

    private static final Instant V4 = RankEngine.V4_START.plusSeconds(36_000);

    private static Result v4(State start, RankTopicXp.Paid paid, Event... events) {
        return RankEngine.run(start, RankEngine.Placement.NONE, List.of(), Set.of(), Map.of(), List.of(events), RankEngine.PracticeGames.ON,
                Set.of(), paid);
    }

    private static RankTopicXp.Paid paid(Map<String, String> work) {
        return new RankTopicXp.Paid(work, Map.of(), Set.of(), Set.of());
    }

    @Test
    void v4RushedIsUnderThreeSecondsAQuestionAndBelowFive() {
        assertThat(RankEngine.tooFast(java.time.Duration.ofSeconds(90), 22)).isFalse(); // 1:30 for 22 questions is fine
        assertThat(RankEngine.tooFast(java.time.Duration.ofSeconds(65), 22)).isTrue();
        assertThat(RankEngine.tooFast(java.time.Duration.ofSeconds(66), 22)).isFalse();
        assertThat(v4(State.of("bac", 2, 100), RankTopicXp.Paid.NONE, Event.submit("a1", V4, 4.9, false, true)).changes().getFirst().reasons())
                .contains(new Reason("RUSHED", -20));
        assertThat(v4(State.of("bac", 2, 100), RankTopicXp.Paid.NONE, Event.submit("a1", V4, 5, false, true)).changes().getFirst().reasons())
                .noneMatch(r -> r.reason().equals("RUSHED"));
    }

    @Test
    void v4BonusIsPaidOncePerAssignmentFromNinetyPercent() {
        Event first = Event.submit("a1", V4, 8.9, false, false).withTopic(100, 0);
        Event ninety = Event.submit("a1", V4.plusSeconds(60), 9, false, false).asRetry("x2", 2, true).withTopic(100, 0.89);
        Event full = Event.submit("a1", V4.plusSeconds(120), 10, false, false).asRetry("x3", 3, true).withTopic(100, 0.9);
        Result result = v4(State.of("bk", 2, 0), RankTopicXp.Paid.NONE, first, ninety, full);
        assertThat(result.changes()).extracting(Change::delta).containsExactly(89 + 20, 1 + 100, 10);
        // Paid in an earlier append: never again. A 100% before v4 was paid by v3; a 95% was not, so it can still earn it.
        assertThat(v4(State.of("bk", 2, 0), new RankTopicXp.Paid(Map.of(), Map.of(), Set.of("a1"), Set.of()), full).changes().getFirst().delta()).isEqualTo(10);
        assertThat(v4(State.of("bk", 2, 0), RankTopicXp.Paid.NONE, full.withTopic(100, 1)).changes().getFirst().delta()).isZero();
        assertThat(v4(State.of("bk", 2, 0), RankTopicXp.Paid.NONE, full.withTopic(100, 0.95)).changes().getFirst().delta()).isEqualTo(105);
    }

    @Test
    void v4SelfStudyHasNoBonusAndTheCutOffPartIsStillOwedTheNextDay() {
        Map<String, String> work = Map.of("p1", "q|1", "p2", "q|1", "p3", "q|1", "p4", "q|1");
        Event capped = Event.practice("p1", V4, 10, 10, null, 1, true).withTopic(1200, 0);
        Event sameDay = Event.practice("p2", V4.plusSeconds(60), 10, 10, null, 2, false).withTopic(1200, 1);
        Event nextDay = Event.practice("p3", V4.plusSeconds(86_400), 10, 10, null, 3, false).withTopic(1200, 1);
        Event again = Event.practice("p4", V4.plusSeconds(86_460), 10, 10, null, 4, false).withTopic(1200, 1);
        Result result = v4(State.of("bk", 4, 0), paid(work), capped, sameDay, nextDay, again);
        assertThat(result.changes()).extracting(Change::delta).containsExactly(1000, 0, 200, 0);
        assertThat(result.changes().get(2).reasons()).containsExactly(new Reason("PRACTICE_REST", 200));
        assertThat(result.changes().get(3).reasons()).containsExactly(new Reason("NOT_BETTER", 0));
    }

    @Test
    void v5SelfStudyPaysTheTopicOnceMoreAtTheFirstFullMarksOfAWeek() {
        Instant monday = RankTopicXp.V5_START;
        Map<String, String> work = Map.of("p0", "q|1", "p1", "q|1", "p2", "q|1", "p3", "q|1", "p4", "q|1", "p5", "q|1");
        Result result = v4(State.of("bk", 4, 0), paid(work),
                Event.practice("p0", monday.minusSeconds(1), 10, 10, null, 1, true).withTopic(100, 0), // the last second of v4
                Event.practice("p1", monday, 6, 10, null, 2, true).withTopic(100, 0),
                Event.practice("p2", monday.plusSeconds(60), 10, 10, null, 3, true).withTopic(100, 0.6),
                Event.practice("p3", monday.plusSeconds(120), 10, 10, null, 4, false).withTopic(100, 1),
                Event.practice("p4", monday.plusSeconds(180), 7, 10, null, 5, false).withTopic(100, 1),
                Event.practice("p5", monday.plusSeconds(7 * 86_400), 10, 10, null, 6, true).withTopic(100, 0));
        assertThat(result.changes()).extracting(Change::delta).containsExactly(100, 60, 140, 0, 0, 200);
        assertThat(result.changes().get(2).reasons()).containsExactly(new Reason("PRACTICE", 40), new Reason("PRACTICE_FULL", 100));
    }

    // ---- rank v6 (27/12/2026, erg-system#539) ----

    @Test
    void v6WorkWithMoreThanHalfWrongOrRushedEarnsNothing() {
        Instant v6 = RankTopicXp.V6_START;
        State start = State.of("bac", 2, 100);
        assertThat(v4(start, RankTopicXp.Paid.NONE, Event.submit("a1", v6, 4.9, false, true).withTopic(100, 0)).changes().getFirst().reasons())
                .containsExactly(new Reason("ACCURACY", 0), new Reason("LOW_ACCURACY", 0));
        assertThat(v4(start, RankTopicXp.Paid.NONE, Event.submit("a1", v6, 5, false, false).withTopic(100, 0)).changes().getFirst().delta())
                .isEqualTo(50 + 20); // exactly half right still earns
        assertThat(v4(start, RankTopicXp.Paid.NONE, Event.submit("a1", v6, 4, true, false).withTopic(100, 0)).changes().getFirst().delta())
                .isEqualTo(-40); // late stays a penalty of its own
        assertThat(v4(start, RankTopicXp.Paid.NONE, Event.submit("a1", v6.minusSeconds(1), 4, false, true).withTopic(100, 0)).changes()
                .getFirst().delta()).isEqualTo(40 + 20 - 20); // the last second before v6
    }

    @Test
    void v6SelfStudyAndRedosBelowHalfEarnNothingAndTheNextGoodRunIsPaidInFull() {
        Instant v6 = RankTopicXp.V6_START;
        Result practice = v4(State.of("bk", 4, 0), paid(Map.of("p1", "q|1", "p2", "q|1")),
                Event.practice("p1", v6, 4, 10, null, 1, true).withTopic(100, 0),
                Event.practice("p2", v6.plusSeconds(60), 8, 10, null, 2, true).withTopic(100, 0.4));
        assertThat(practice.changes()).extracting(Change::delta).containsExactly(0, 80);
        assertThat(practice.changes().getFirst().reasons()).containsExactly(new Reason("PRACTICE", 0), new Reason("LOW_ACCURACY", 0));
        Event redo = Event.submit("a1", v6, 4, false, false).asRetry("x2", 2, true).withTopic(100, 0);
        assertThat(v4(State.of("bk", 4, 0), RankTopicXp.Paid.NONE, redo).changes().getFirst().delta()).isZero();
    }

    @Test
    void v6AMissedAssignmentCostsMoreTheHigherTheTier() {
        Instant v6 = RankTopicXp.V6_START;
        assertThat(RankEngine.LADDER).extracting(tier -> RankTopicXp.missedXp(V2, tier, v6))
                .containsExactly(-100, -110, -120, -135, -150, -175, -185, -200, -200);
        assertThat(RankTopicXp.missedXp(V2, "kc", v6.minusSeconds(1))).isEqualTo(-100);
        assertThat(RankEngine.run(State.of("vang", 2, 500), List.of(Event.missed("a1", v6))).state()).isEqualTo(State.of("vang", 2, 350));
    }

    @Test
    void v5WhatTheDayLimitCutsOffTheFullMarksIsOwedTheNextDay() {
        Instant monday = RankTopicXp.V5_START;
        Map<String, String> work = Map.of("p1", "q|1", "p2", "q|1", "p3", "q|1");
        Result result = v4(State.of("bk", 4, 0), paid(work),
                Event.practice("p1", monday, 10, 10, null, 1, true).withTopic(600, 0),
                Event.practice("p2", monday.plusSeconds(86_400), 10, 10, null, 2, false).withTopic(600, 1),
                Event.practice("p3", monday.plusSeconds(86_460), 10, 10, null, 3, false).withTopic(600, 1));
        assertThat(result.changes()).extracting(Change::delta).containsExactly(1000, 200, 0);
        assertThat(result.changes().get(1).reasons()).containsExactly(new Reason("PRACTICE_REST", 200));
    }

    @Test
    void v4AMemorisedSelfStudyIsNoSeriesGameButABetterOneLaterThatDayIs() {
        State series = new State("bk", 1, 1500, true, 1, 0, 0);
        Event known = Event.practice("p1", V4, 10, 10, null, 5, false).withTopic(100, 1);
        RankTopicXp.Paid all = new RankTopicXp.Paid(Map.of("p1", "q|1", "p2", "q|2"),
                Map.of("q|1|2026-12-21", 100), Set.of(), Set.of());
        assertThat(v4(series, all, known).state()).isEqualTo(series);
        Event better = Event.practice("p2", V4.plusSeconds(60), 9, 10, null, 1, true).withTopic(100, 0);
        assertThat(v4(series, all, known, better).state().tier()).isEqualTo("lb");
    }

    @Test
    void theRefundIsWhatTheRushedPenaltyCost() {
        Instant v2 = RankEngine.V2_START.plusSeconds(3600);
        assertThat(RankTopicXp.rushedCost(List.of(new Reason("ACCURACY", 68), new Reason("ON_TIME", 20), new Reason("RUSHED", -20)), v2, 1, "go")).isEqualTo(20);
        // Third run at Bạch kim: 70% of 20, times 175%.
        assertThat(RankTopicXp.rushedCost(List.of(new Reason("ACCURACY", 80), new Reason("ON_TIME", 20), new Reason("RUSHED", -20),
                new Reason("REDO", -24), new Reason("TIER_BONUS", 42)), v2, 3, "bk")).isEqualTo(25);
        assertThat(RankTopicXp.rushedCost(List.of(new Reason("ACCURACY", 80)), v2, 1, "go")).isZero();
    }
}
