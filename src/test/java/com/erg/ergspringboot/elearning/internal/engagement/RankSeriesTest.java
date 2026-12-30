package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Change;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Placement;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Reason;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import com.erg.ergspringboot.elearning.internal.engagement.RankSeriesService.Plan;
import com.erg.ergspringboot.elearning.internal.engagement.RankSeriesService.Row;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** #272: self-study as a series game, the teacher's cancel / win, and the make-up of the series stuck since 17/12/2026 (idempotent). */
class RankSeriesTest {

    private static final State SERIES = new State("bk", 1, 1500, true, 0, 0, 0);

    /** 10:00 Vietnam time of {@code day} December 2026. */
    private static Instant day(int day) {
        return Instant.parse("2026-12-%02dT03:00:00Z".formatted(day));
    }

    private static Event practice(String id, Instant at, int correct) {
        return Event.practice(id, at, correct, 10, null, 1, true);
    }

    private static Result run(State start, Map<LocalDate, Integer> practicedBefore, Event... events) {
        return RankEngine.run(start, Placement.NONE, List.of(), Set.of(), practicedBefore, List.of(events));
    }

    @Test
    void theFirstSelfStudyOfADayIsASeriesGameAndTwoWinsPromote() {
        Result first = run(SERIES, Map.of(), practice("p1", day(18), 9), practice("p2", day(18).plusSeconds(3600), 10));
        // The second one of the same day is not a game: 1 win so far, still in the series.
        assertThat(first.state()).isEqualTo(new State("bk", 1, 1500, true, 1, 0, 0));
        assertThat(first.changes().getFirst().reasons()).contains(new Reason("SERIES_WIN", 0));
        assertThat(first.changes().get(1).reasons()).doesNotContain(new Reason("SERIES_WIN", 0));

        Result second = run(SERIES, Map.of(), practice("p1", day(18), 9), practice("p3", day(19), 8));
        assertThat(second.state().tier()).isEqualTo("lb");
        assertThat(second.moves()).hasSize(1);
    }

    @Test
    void aLowSelfStudyIsALossAndTheDayHasNoSecondGame() {
        Result result = run(SERIES, Map.of(), practice("p1", day(18), 5), practice("p2", day(18).plusSeconds(60), 10));
        assertThat(result.state()).isEqualTo(new State("bk", 1, 1500, true, 0, 1, 0));
        assertThat(result.changes().getFirst().reasons()).contains(new Reason("SERIES_LOSS", 0));
        // Two losses on two days fail the series: back to half a division.
        Result failed = run(SERIES, Map.of(), practice("p1", day(18), 5), practice("p3", day(19), 2));
        assertThat(failed.state()).isEqualTo(new State("bk", 1, RankEngine.divisionXp("bk") / 2, false, 0, 0, 0));
    }

    @Test
    void aSelfStudyThatAlreadyHadOneToday_aRedoAndOneBeforeTheStartAreNotGames() {
        // The ledger already has a self-study of 18/12 (the first of that day was written earlier).
        Result written = run(SERIES, Map.of(LocalDate.of(2026, 12, 18), 40), practice("p2", day(18), 10));
        assertThat(written.state().seriesWins()).isZero();
        Result early = run(SERIES, Map.of(), practice("p0", day(16), 10));
        assertThat(early.state().seriesWins()).isZero();
        Result redo = run(SERIES, Map.of(), Event.submit("a1", day(18), 10, false, false).asRetry("x2", 2, true));
        assertThat(redo.state().seriesWins()).isZero();
        assertThat(redo.changes().getFirst().reasons()).noneMatch(r -> r.reason().startsWith("SERIES_"));
    }

    @Test
    void aSelfStudyThatEarnsNothingStillCountsAsTheDaysGame() {
        Event notBetter = Event.practice("p1", day(18), 9, 10, null, 2, false);
        Result result = run(SERIES, Map.of(), notBetter);
        assertThat(result.state().seriesWins()).isEqualTo(1);
        assertThat(result.changes().getFirst().reasons()).containsExactly(new Reason("NOT_BETTER", 0), new Reason("SERIES_WIN", 0));
    }

    @Test
    void outsideASeriesASelfStudyGameChangesNothing() {
        Result result = run(State.of("bk", 2, 100), Map.of(), practice("p1", day(18), 10));
        assertThat(result.state().series()).isFalse();
        assertThat(result.changes().getFirst().reasons()).noneMatch(r -> r.reason().startsWith("SERIES_"));
    }

    @Test
    void aTeacherCancelsToHalfADivisionAndTheSecondManualWinPromotes() {
        State oneWin = new State("bk", 1, 1500, true, 1, 0, 0);
        assertThat(RankSeriesService.cancelled(oneWin)).isEqualTo(new State("bk", 1, RankEngine.divisionXp("bk") / 2, false, 0, 0, 0));
        assertThat(RankEngine.move(SERIES, 0, true, true, day(18))).isEqualTo(oneWin);
        State promoted = RankEngine.move(oneWin, 0, true, true, day(18));
        assertThat(promoted.tier()).isEqualTo("lb");
        assertThat(promoted.series()).isFalse();
        assertThat(promoted.shield()).isEqualTo(RankEngine.SHIELD_GAMES);
    }

    @Test
    void aPupilWithoutATierYetHasTheUsualSeriesLength() {
        assertThat(RankSeats.seriesGames(null, day(28))).isEqualTo(3);
    }

    @Test
    void fromTheFifthRulesOnTheSeriesAboveBachKimTakesThreeWinsOfFive() {
        State emerald = new State("lb", 1, 2200, true, 2, 0, 0);
        assertThat(RankEngine.move(emerald, 0, true, true, day(28)).tier()).isEqualTo("kc");
        assertThat(emerald.seriesGamesLeft(day(28))).isEqualTo(3);
        // Two losses no longer end it, the third does: back to half a division.
        State twoLost = new State("lb", 1, 2200, true, 1, 2, 0);
        assertThat(RankEngine.move(new State("lb", 1, 2200, true, 1, 1, 0), 0, true, false, day(28))).isEqualTo(twoLost);
        assertThat(RankEngine.move(twoLost, 0, true, false, day(28))).isEqualTo(new State("lb", 1, 1100, false, 0, 0, 0));
        // One win is not enough any more; before 28/12, and for Bạch kim after it, two still are.
        State oneWin = new State("lb", 1, 2200, true, 1, 0, 0);
        assertThat(RankEngine.move(oneWin, 0, true, true, day(28))).isEqualTo(emerald);
        assertThat(RankEngine.move(oneWin, 0, true, true, day(27)).tier()).isEqualTo("kc");
        assertThat(RankEngine.move(new State("bk", 1, 1500, true, 1, 0, 0), 0, true, true, day(28)).tier()).isEqualTo("lb");
    }

    // ---- the make-up ----

    private static final Instant ENTERED = Instant.parse("2026-12-17T02:00:00Z");

    private static List<Row> ledger(Event... events) {
        return ledger("PRACTICE:50", events);
    }

    private static List<Row> ledger(String practiceReasons, Event... events) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("r0", "a0", "SUBMIT", null, 100, "bk", 1, 1500, ENTERED, "ACCURACY:100")); // the hand-in that filled division I: the series starts
        for (Event event : events) rows.add(new Row("r-" + event.assignmentId(), event.assignmentId(), "PRACTICE", null, 50, "bk", 1, 1500, event.at(), practiceReasons));
        return rows;
    }

    @Test
    void theMakeUpPromotesOnTwoWinsAndPaysEachLaterAssignmentItsOwnRow() {
        Event a = practice("p18", day(18), 9);
        Event b = practice("p19", day(19), 10);
        Event c = practice("p20", day(20), 9);
        Plan plan = RankSeriesService.replay(SERIES, ledger(a, b, c), List.of(a, b, c), List.of());

        assertThat(plan.note()).isNull();
        assertThat(plan.changed()).isTrue();
        assertThat(plan.result().state().tier()).isEqualTo("lb");
        assertThat(plan.newMoves()).hasSize(1);
        // The two winning games get a row of their own (0 XP: the promotion resets the bar); the XP after it comes back per assignment.
        assertThat(plan.credits()).extracting(c2 -> c2.change().assignmentId()).containsExactly("p18", "p19", "p20");
        assertThat(plan.credits().get(0).xp()).isZero();
        assertThat(plan.credits().get(1).xp()).isZero();
        assertThat(plan.credits().get(2).xp()).isPositive();
    }

    @Test
    void aSelfStudyUnderEightIsNotHeldAgainstTheStudentInHindsight() {
        Event a = practice("p18", day(18), 4);
        Event b = practice("p19", day(19), 9);
        Event c = practice("p20", day(20), 9);
        Plan plan = RankSeriesService.replay(SERIES, ledger(a, b, c), List.of(a, b, c), List.of());
        // 18/12 is no game (a loss would not count back), 19/12 and 20/12 win: promoted on the 20th.
        assertThat(plan.result().state().tier()).isEqualTo("lb");
        assertThat(plan.credits()).extracting(c2 -> c2.change().assignmentId()).doesNotContain("p18");
    }

    @Test
    void runningTheMakeUpAgainChangesNothing() {
        Event a = practice("p18", day(18), 9);
        Event b = practice("p19", day(19), 10);
        Event c = practice("p20", day(20), 9);
        List<Row> rows = ledger(a, b, c);
        Plan first = RankSeriesService.replay(SERIES, rows, List.of(a, b, c), List.of());

        // After the write: the stored state is the fresh one and the credit rows are in the ledger.
        List<Row> written = new ArrayList<>(rows);
        first.credits().forEach(credit -> written.add(new Row("b-" + credit.change().assignmentId(), credit.change().assignmentId(), "SERIES_BACKFILL",
                null, credit.xp(), credit.change().tier(), credit.change().division(), credit.change().lpAfter(), credit.change().at(), "SERIES_BACKFILL:" + credit.xp())));
        Plan second = RankSeriesService.replay(first.result().state(), written, List.of(a, b, c), List.of());
        assertThat(second.note()).isNotNull();

        // Still in a series after one win: the stored 1-0 no longer matches the old rules, so nothing is paid twice.
        Plan one = RankSeriesService.replay(SERIES, ledger(a), List.of(a), List.of());
        assertThat(one.result().state()).isEqualTo(new State("bk", 1, 1500, true, 1, 0, 0));
        List<Row> oneWritten = new ArrayList<>(ledger(a));
        one.credits().forEach(credit -> oneWritten.add(new Row("b-1", credit.change().assignmentId(), "SERIES_BACKFILL", null, credit.xp(), "bk", 1, 1500,
                credit.change().at(), "SERIES_BACKFILL:" + credit.xp())));
        assertThat(RankSeriesService.replay(one.result().state(), oneWritten, List.of(a), List.of()).note()).isNotNull();
    }

    @Test
    void aSelfStudyTheJobAlreadyCountedAfterTheDeployStaysAGameEvenWhenLost() {
        Event a = practice("p18", day(18), 4); // the new rule ran first: a loss, 0-1 stored
        Event b = practice("p19", day(19), 9);
        Event c = practice("p20", day(20), 9);
        List<Row> rows = ledger("PRACTICE:50,SERIES_LOSS:0", a);
        rows.addAll(ledger(b, c).subList(1, 3));
        Plan plan = RankSeriesService.replay(new State("bk", 1, 1500, true, 0, 1, 0), rows, List.of(a, b, c), List.of());
        assertThat(plan.note()).isNull();
        // The real loss stays; the two wins after it promote (2 wins before 2 losses).
        assertThat(plan.result().state().tier()).isEqualTo("lb");
        // Without the marker the stored 0-1 cannot be explained: left alone.
        assertThat(RankSeriesService.replay(new State("bk", 1, 1500, true, 0, 1, 0), ledger(a, b, c), List.of(a, b, c), List.of()).note()).isNotNull();
    }

    @Test
    void aStoredXpTheHandInsDoNotExplainIsLeftAlone() {
        Event a = practice("p18", day(18), 9);
        assertThat(RankSeriesService.replay(new State("bk", 1, 1400, true, 1, 0, 0), ledger(a), List.of(a), List.of()).note()).isNotNull();
    }

    @Test
    void theVietnamDayDecidesWhichSelfStudyIsTheFirst() {
        // 23:30 on 18/12 and 00:30 on 19/12 Vietnam time are two days, so two games (two wins promote).
        Result split = run(SERIES, Map.of(), practice("p1", Instant.parse("2026-12-18T16:30:00Z"), 9), practice("p2", Instant.parse("2026-12-18T17:30:00Z"), 9));
        assertThat(split.state().tier()).isEqualTo("lb");
        // 22:30 and 23:30 on 18/12 are one day: one game.
        Result same = run(SERIES, Map.of(), practice("p1", Instant.parse("2026-12-18T15:30:00Z"), 9), practice("p2", Instant.parse("2026-12-18T16:30:00Z"), 9));
        assertThat(same.state().seriesWins()).isEqualTo(1);
    }

    @Test
    void theTeacherActionNeedsAReasonAndASeriesAndCancelsOrWins() {
        assertThatThrownBy(() -> RankSeriesService.reason("  ")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> RankSeriesService.reason(null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> RankSeriesService.action("PAUSE")).isInstanceOf(BadRequestException.class);
        assertThat(RankSeriesService.action(" win ")).isEqualTo("WIN");
        assertThat(RankSeriesService.reason(" Bài giấy ")).isEqualTo("Bài giấy");
        assertThatThrownBy(() -> RankSeriesService.decide(State.of("bk", 1, 10), 0, "WIN", day(18))).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> RankSeriesService.decide(null, 0, "WIN", day(18))).isInstanceOf(ConflictException.class);
        assertThat(RankSeriesService.decide(SERIES, 0, "CANCEL", day(18)).series()).isFalse();
        assertThat(RankSeriesService.decide(SERIES, 0, "WIN", day(18)).seriesWins()).isEqualTo(1);
    }

    @Test
    void aStaleScreenOrDoubleClickIsRefusedAndThePlacementWinsSurvive() {
        RankSeriesService.expect(new State("bk", 1, 1500, true, 1, 0, 0), 1, 0);
        assertThatThrownBy(() -> RankSeriesService.expect(new State("bk", 1, 1500, true, 1, 0, 0), 0, 0)).isInstanceOf(ConflictException.class);
        assertThat(new RankSeriesService.Stored(SERIES, 0, 3).settled()).isEqualTo(new Placement(0, 3));
    }

    @Test
    void aMissedAndASubmitOfOneAssignmentGetDifferentBackfillKeys() {
        Change missed = new Change("a1", "MISSED", day(18), 0, List.of(), 0, "bk", 1, null, "bk", 0, null, null);
        Change submit = new Change("a1", "SUBMIT", day(18), 0, List.of(), 0, "bk", 1, null, "bk", 0, null, null);
        Change redo = new Change("a1", "REDO", day(18), 0, List.of(), 0, "bk", 1, "att-1", "bk", 2, null, null);
        assertThat(RankSeriesService.backfillAttempt(missed)).isNotEqualTo(RankSeriesService.backfillAttempt(submit));
        assertThat(RankSeriesService.backfillAttempt(redo)).isEqualTo("att-1");
    }

    @Test
    void aStoredSeriesThatTheHandInsDoNotExplainIsLeftAlone() {
        Event a = practice("p18", day(18), 9);
        // Stored 1-0 although nothing but a self-study (never a game before) happened: the replay cannot reproduce it.
        Plan plan = RankSeriesService.replay(new State("bk", 1, 1500, true, 1, 0, 0), ledger(a), List.of(a), List.of());
        assertThat(plan.note()).isNotNull();
    }
}
