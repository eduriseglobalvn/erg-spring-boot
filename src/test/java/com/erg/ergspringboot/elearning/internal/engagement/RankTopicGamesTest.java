package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Placement;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import com.erg.ergspringboot.elearning.internal.engagement.RankTopicGames.Practice;
import com.erg.ergspringboot.elearning.internal.engagement.RankTopicGames.Work;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Rank v7 (#201): a series game is a whole topic. */
class RankTopicGamesTest {

    private static final Instant OPENED = RankTopicGames.V7_START.minusSeconds(86_400);
    private static final State SERIES = new State("bk", 1, 1500, true, 1, 0, 0);

    private static Instant at(int hours) {
        return RankTopicGames.V7_START.plusSeconds(3_600L * hours);
    }

    private static Event submit(String id, int hours, double score) {
        return Event.submit(id, at(hours), score, false, false);
    }

    private static Work work(String id, Integer dueHour, Integer handedInHour) {
        return new Work(id, "topic", OPENED, dueHour == null ? null : at(dueHour), handedInHour == null ? null : at(handedInHour));
    }

    private static Map<String, Double> games(List<Event> events, Work... works) {
        return RankTopicGames.games(events, List.of(works), Map.of(), Map.of());
    }

    @Test
    void onlyTheHandInThatCompletesTheTopicIsAGameScoredByTheAverage() {
        List<Event> events = List.of(submit("a", 1, 10), submit("b", 2, 7));
        assertThat(games(events.subList(0, 1), work("a", null, 1), work("b", null, null))).isEmpty();
        assertThat(games(events, work("a", null, 1), work("b", null, 2))).isEqualTo(Map.of("b|SUBMIT", 8.5));
    }

    @Test
    void aMissedDeadlineCountsZeroAndCompletesTheTopicAndItsLateHandInIsNoNewGame() {
        List<Event> events = List.of(submit("a", 1, 10), Event.missed("b", at(5)), submit("b", 9, 10));
        assertThat(games(events, work("a", null, 1), work("b", 4, 9))).isEqualTo(Map.of("b|MISSED", 5.0));
    }

    @Test
    void workGivenLaterMakesANewGameOfItsOwnAndScheduledWorkBlocksNothing() {
        Work later = new Work("c", "topic", at(5), null, at(6));
        assertThat(games(List.of(submit("a", 1, 4), submit("c", 6, 9)), work("a", null, 1), later))
                .isEqualTo(Map.of("a|SUBMIT", 4.0, "c|SUBMIT", 9.0));
    }

    @Test
    void workHandedInBeforeTheRuleWasAGameAlreadyAndIsNotCountedAgain() {
        Event before = Event.submit("a", RankTopicGames.V7_START.minusSeconds(60), 2, false, false);
        assertThat(games(List.of(before, submit("b", 1, 9)), work("a", null, -1), work("b", null, 1))).isEqualTo(Map.of("b|SUBMIT", 9.0));
    }

    @Test
    void selfStudyIsAGameOnceEveryPartOfTheTopicIsDone() {
        Map<String, String> attempts = Map.of("p1", "q1|1", "p2", "q1|2", "p3", "q2|0", "p4", "q1|1");
        Practice topic = new Practice("topic", Set.of("q1|1", "q1|2", "q2|1"));
        List<Event> events = List.of(practice("p1", 1, 8), practice("p2", 30, 8), practice("p3", 60, 10), practice("p4", 90, 10));
        Map<String, Double> games = RankTopicGames.games(events, List.of(), attempts, Map.of("q1", topic, "q2", topic));
        assertThat(games).containsOnlyKeys("p3|PRACTICE");
        assertThat(games.get("p3|PRACTICE")).isBetween(8.6, 8.7);
    }

    private static Event practice(String id, int hours, int correct) {
        return Event.practice(id, at(hours), correct, 10, null, 1, true);
    }

    @Test
    void theEngineKeepsTheResultsOfTheSeriesAndMovesItByTopicsOnly() {
        List<Event> events = List.of(submit("a", 1, 10), submit("b", 2, 7));
        assertThat(run(events, Map.of()).state()).isEqualTo(SERIES);
        assertThat(run(events, Map.of("b|SUBMIT", 8.5)).state().tier()).isEqualTo("lb");
        State lost = run(events, Map.of("b|SUBMIT", 7.5)).state();
        assertThat(lost).isEqualTo(new State("bk", 1, 1500, true, 1, 1, 0));
        assertThat(run(List.of(practice("p1", 1, 10)), Map.of()).state()).isEqualTo(SERIES);
        // The day before the rule every hand-in is still a game.
        Event old = Event.submit("a", RankTopicGames.V7_START.minusSeconds(60), 9, false, false);
        assertThat(run(List.of(old), Map.of()).state().tier()).isEqualTo("lb");
    }

    private static RankEngine.Result run(List<Event> events, Map<String, Double> games) {
        return RankEngine.run(SERIES, Placement.NONE, List.of(), Set.of(), Map.of(), events, RankEngine.PracticeGames.ON, Set.of(),
                RankTopicXp.Paid.NONE.withGames(games));
    }
}
