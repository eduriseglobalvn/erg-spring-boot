package com.erg.ergspringboot.timekeeping.internal.school;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.calendar.TeachingPeriodReadPort.TeachingPeriod;
import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment.Slot;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SlotTimetableTest {

    /** Wednesday 18/11/2026, Vietnam time. */
    private static TeachingPeriod period(String from, String to, int periodNo, int count) {
        return new TeachingPeriod("e-" + from, "u1", "Người A", "MAIN", "c1", "6A1", "s1", "Tin học", "sc1", "Trường A",
                "l1", "Khối 6", Instant.parse("2026-11-18T" + from + ":00+07:00"),
                Instant.parse("2026-11-18T" + to + ":00+07:00"), periodNo, count, "grade-6", List.of());
    }

    private static final TeachingPeriod BLOCK = period("14:00", "15:30", 6, 2);
    private static final TeachingPeriod SIXTH = period("14:00", "14:45", 6, 1);
    private static final TeachingPeriod SEVENTH = period("14:45", "15:30", 7, 1);

    private static Slot slot(TeachingPeriod p) {
        return SlotTimetable.options(List.of(p)).getFirst();
    }

    @Test
    void aSlotIsNamedByWeekdayHalfAndPeriodNumber() {
        assertThat(slot(BLOCK)).isEqualTo(new Slot("3-PM-6", 3, 6, 2, "14:00", "15:30", "6A1", "Tin học"));
        assertThat(slot(period("08:00", "08:45", 2, 1)).slotId()).isEqualTo("3-AM-2");
    }

    @Test
    void aSplitBlockKeepsBothHalvesRequired() {
        assertThat(SlotTimetable.matches(slot(BLOCK), SIXTH)).isTrue();
        assertThat(SlotTimetable.matches(slot(BLOCK), SEVENTH)).isTrue();
        assertThat(SlotTimetable.options(List.of(SIXTH, SEVENTH))).extracting(Slot::slotId)
                .containsExactly("3-PM-6", "3-PM-7");
    }

    @Test
    void aMergedBlockStillMatchesTheOldSlots() {
        assertThat(SlotTimetable.matches(slot(SEVENTH), BLOCK)).isTrue();
        assertThat(SlotTimetable.matches(slot(SIXTH), BLOCK)).isTrue();
        assertThat(SlotTimetable.options(List.of(BLOCK))).extracting(Slot::slotId).containsExactly("3-PM-6");
    }

    @Test
    void anotherNumberHalfOrDayDoesNotMatch() {
        Slot sixth = slot(SIXTH);
        assertThat(SlotTimetable.matches(sixth, SEVENTH)).isFalse();
        assertThat(SlotTimetable.matches(sixth, period("08:00", "08:45", 6, 1))).isFalse();
        assertThat(SlotTimetable.matches(new Slot("4-PM-6", 4, 6, 1, "14:00", "14:45", null, null), SIXTH)).isFalse();
    }

    @Test
    void slotIdsStayUniqueWhenTwoEventsStartOnOnePeriodAndTheNearestGivesTheTimes() {
        TeachingPeriod nextWeek = new TeachingPeriod("e2", "u1", "Người A", "MAIN", "c2", "7A1", "s1", "Tin học", "sc1",
                "Trường A", "l1", "Khối 7", Instant.parse("2026-11-25T14:05:00+07:00"),
                Instant.parse("2026-11-25T15:35:00+07:00"), 6, 2, "grade-7", List.of());

        assertThat(SlotTimetable.options(List.of(nextWeek, SIXTH, BLOCK))).containsExactly(
                new Slot("3-PM-6", 3, 6, 2, "14:00", "14:45", "6A1", "Tin học"));
    }
}
