package com.erg.ergspringboot.lms.internal.classlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LessonScheduleReadPort;
import com.erg.ergspringboot.lms.LessonScheduleReadPort.LessonSlot;
import com.erg.ergspringboot.lms.internal.classlog.PpctCounter.PeriodKey;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PpctCounterTest {

    private static LessonSlot slot(String event, String cls, String subject, String date, int start, int count) {
        return new LessonSlot(event, cls, subject, LocalDate.parse(date), start, count);
    }

    private static final LocalDate START = LocalDate.parse("2026-09-05");

    private static Map<PeriodKey, Integer> number(List<LessonSlot> slots) {
        return PpctCounter.number(slots, LocalDate.parse("2026-11-09"), Set.of());
    }

    @Test
    void theWeeksBeforeALateTimetableCountWithItsWeekdaysWithoutTheDaysOff() {
        // two periods every Thursday, timetable entered from 10/12: 13 Thursdays from 10/09 to 03/12 come before it
        List<LessonSlot> slots = List.of(slot("a", "6/5", "ic3", "2026-12-10", 6, 2), slot("b", "6/5", "ic3", "2026-12-17", 6, 2),
                slot("c", "6/5", "ic3", "2026-12-24", 6, 2), slot("d", "6/5", "ic3", "2026-12-31", 6, 2));
        assertThat(PpctCounter.number(slots, START, Set.of())).containsEntry(new PeriodKey("a", 6), 27)
                .containsEntry(new PeriodKey("d", 6), 33).containsEntry(new PeriodKey("d", 7), 34);
        assertThat(PpctCounter.number(slots, START, Set.of(LocalDate.parse("2026-10-15")))).containsEntry(new PeriodKey("d", 6), 31);
    }

    @Test
    void aPartFirstWeekDoesNotHalveThePatternAndATimetableFromWeekOneAddsNothing() {
        List<LessonSlot> part = List.of(slot("a", "6A1", "ic3", "2026-09-24", 1, 1),
                slot("b", "6A1", "ic3", "2026-09-28", 1, 1), slot("c", "6A1", "ic3", "2026-10-01", 1, 1));
        // Mondays 07, 14, 21 and Thursdays 10, 17
        assertThat(PpctCounter.number(part, START, Set.of())).containsEntry(new PeriodKey("a", 1), 6);

        List<LessonSlot> weekOne = List.of(slot("a", "6A1", "ic3", "2026-09-10", 1, 1), slot("b", "6A1", "ic3", "2026-09-14", 1, 1),
                slot("c", "6A1", "ic3", "2026-09-17", 1, 1));
        assertThat(PpctCounter.number(weekOne, START, Set.of())).containsEntry(new PeriodKey("a", 1), 1);
    }

    @Test
    void aTwoPeriodEventGivesNAndNPlusOneAndLaterDaysContinue() {
        Map<PeriodKey, Integer> ppct = number(List.of(
                slot("e2", "6A6", "tin", "2026-11-12", 3, 1),
                slot("e1", "6A6", "tin", "2026-11-09", 1, 2)));

        assertThat(ppct).containsEntry(new PeriodKey("e1", 1), 1).containsEntry(new PeriodKey("e1", 2), 2)
                .containsEntry(new PeriodKey("e2", 3), 3);
    }

    @Test
    void classesAndSubjectsAreCountedSeparately() {
        Map<PeriodKey, Integer> ppct = number(List.of(
                slot("a", "6A6", "tin", "2026-11-09", 1, 1),
                slot("b", "6A7", "tin", "2026-11-09", 2, 1),
                slot("c", "6A6", "toan", "2026-11-09", 3, 1)));

        assertThat(ppct.values()).containsOnly(1);
    }

    @Test
    void cancelledPeriodsAreNotCountedBecauseThePortOnlyReturnsPublishedSlots() {
        LessonScheduleReadPort port = mock(LessonScheduleReadPort.class);
        // The cancelled 10/11 event is absent from the port's answer: 12/11 is the 2nd period, not the 3rd.
        when(port.publishedSlots("t", List.of("6A6"), List.of("tin"), LocalDate.parse("2026-11-09"), LocalDate.parse("2026-12-04")))
                .thenReturn(List.of(slot("e1", "6A6", "tin", "2026-11-09", 1, 1), slot("e3", "6A6", "tin", "2026-11-12", 1, 1)));

        Map<PeriodKey, Integer> ppct = new PpctCounter(port).positions(
                "t", List.of("6A6"), List.of("tin"), LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-13"), Set.of());

        assertThat(ppct).containsEntry(new PeriodKey("e3", 1), 2);
    }
}
