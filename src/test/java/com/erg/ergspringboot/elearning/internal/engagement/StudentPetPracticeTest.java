package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.StudentPetService.PracticeRun;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
                new PracticeRun("a1", at(22, 8), "q|1", 10), new PracticeRun("a2", at(23, 8), "q|1", 8),
                new PracticeRun("a3", at(24, 8), "q|1", 14), new PracticeRun("a4", at(24, 9), "q|2", 5),
                new PracticeRun("a5", at(28, 8), "q|1", 9)));
        assertThat(events).extracting(Event::assignmentId).containsExactly("a1", "a3", "a4", "a5");
        assertThat(events).extracting(Event::correct).containsExactly(10, 4, 5, 9);
    }
}
