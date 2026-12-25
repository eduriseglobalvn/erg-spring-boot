package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.StudentPetService.PracticeRun;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StudentPetPracticeTest {

    private static Instant at(int day, int hour) {
        return LocalDate.of(2026, 12, day).atTime(hour, 0).atZone(LeaderboardXp.ZONE).toInstant();
    }

    @Test
    void correctFallsBackToTheScoreWhenThereAreNoAnswerRows() {
        assertThat(StudentRankService.correct(0, 0, 20, 7.5)).isEqualTo(15);
        assertThat(StudentRankService.correct(20, 12, 20, 7.5)).isEqualTo(12);
    }

    @Test
    void aRetryAddsOnlyWhatBeatsTheBestOfTheSameWeek() {
        // 21/12/2026 is a Monday; 28/12 the next one.
        List<Event> events = StudentPetService.practiceEvents(List.of(
                new PracticeRun("a1", at(22, 8), "q|1", 10, false), new PracticeRun("a2", at(23, 8), "q|1", 8, false),
                new PracticeRun("a3", at(24, 8), "q|1", 14, false), new PracticeRun("a4", at(24, 9), "q|2", 5, false),
                new PracticeRun("a5", at(28, 8), "q|1", 9, false)), Set.of());
        assertThat(events).extracting(Event::assignmentId).containsExactly("a1", "a3", "a4", "a5");
        assertThat(events).extracting(Event::correct).containsExactly(10, 4, 5, 9);
        // The egg: a part's first run of the week, never its retry.
        assertThat(events).extracting(Event::warmth).containsExactly(1, 0, 1, 1);
    }

    @Test
    void selfStudyWarmsTheEggThreeDegreesADayAtMost() {
        List<Event> events = StudentPetService.practiceEvents(List.of(
                new PracticeRun("a1", at(22, 8), "q|1", 5, false), new PracticeRun("a2", at(22, 9), "q|2", 5, false),
                new PracticeRun("a3", at(22, 10), "q|3", 5, false), new PracticeRun("a4", at(22, 11), "q|4", 5, false),
                new PracticeRun("a5", at(23, 8), "q|5", 5, false)), Set.of());
        assertThat(events).extracting(Event::warmth).containsExactly(1, 1, 1, 0, 1);
        assertThat(events).extracting(Event::correct).containsOnly(5);
    }

    @Test
    void aZeroWrittenRunWithoutAnswerRowsGetsOneTopUpKey() {
        List<PracticeRun> runs = List.of(new PracticeRun("a1", at(22, 8), "q|1", 12, true), new PracticeRun("a2", at(22, 9), "q|2", 7, false));
        List<Event> first = StudentPetService.practiceEvents(runs, Set.of("a1", "a2"));
        // a2 has answer rows, so it was never written as 0 by the bug: it keeps the plain key.
        assertThat(first).extracting(Event::kind).containsExactly("PRACFIX", "PRACTICE");
        // The caller drops events whose assignmentId|kind is in the ledger: a second run adds nothing for the top-up.
        Set<String> written = Set.of("a1|PRACTICE", "a1|PRACFIX", "a2|PRACTICE");
        assertThat(StudentPetService.practiceEvents(runs, Set.of("a1")).stream()
                .filter(e -> !written.contains(e.assignmentId() + "|" + e.kind()))).isEmpty();
    }

    @Test
    void theWeekChangesAtMondayMidnightVietnamTime() {
        // Sunday 27/12 23:30 and Monday 28/12 00:30 are different weeks: the second counts whole.
        List<Event> events = StudentPetService.practiceEvents(List.of(
                new PracticeRun("a1", LocalDate.of(2026, 12, 27).atTime(23, 30).atZone(LeaderboardXp.ZONE).toInstant(), "q|1", 10, false),
                new PracticeRun("a2", LocalDate.of(2026, 12, 28).atTime(0, 30).atZone(LeaderboardXp.ZONE).toInstant(), "q|1", 8, false)),
                Set.of());
        assertThat(events).extracting(Event::correct).containsExactly(10, 8);
    }

    @Test
    void noQuestionsMeansNoCorrectAnswers() {
        assertThat(StudentRankService.correct(0, 0, 0, 9.0)).isZero();
    }

    @Test
    void walletTopUpOwesOnlyTheGainOverWhatWasWritten() {
        StudentWalletService.Earned run = new StudentWalletService.Earned("PRACTICE", null, "q|1", "a1", at(22, 8), 12, 6.0, false, false, false, true, false);
        int owed = StudentWalletService.practiceTopUp(run, 0, 0);
        assertThat(owed).isPositive();
        // Once the top-up is written the ledger shows 12 correct: nothing more is owed, and no coins are ever taken.
        assertThat(StudentWalletService.practiceTopUp(run, 0, 12)).isZero();
        assertThat(StudentWalletService.practiceTopUp(run, 10_000, 0)).isZero();
        // A run with answer rows that was graded again is not the bug: no top-up.
        assertThat(StudentWalletService.practiceTopUp(new StudentWalletService.Earned("PRACTICE", null, "q|1", "a1", at(22, 8), 12, 6.0,
                false, false, false, false, false), 0, 0)).isZero();
    }
}
