package com.erg.ergspringboot.timekeeping.internal.school;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.timekeeping.persistence.TkSchoolAssignment;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** The windows of design section 4, for periods 14:00–15:30. */
class SchoolDayTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 12);

    private static Instant at(String time) {
        return DAY.atTime(LocalTime.parse(time)).atZone(VN).toInstant();
    }

    private static final SchoolDay.Times DEFAULTS = new SchoolDay.Times(60, 30, 60);

    private static SchoolDay day(String createdAt, String stoppedAt) {
        TkSchoolAssignment a = new TkSchoolAssignment();
        a.setCreatedAt(OffsetDateTime.ofInstant(at(createdAt), VN));
        a.setStoppedAt(stoppedAt == null ? null : OffsetDateTime.ofInstant(at(stoppedAt), VN));
        return new SchoolDay(a, DAY, at("14:00"), at("15:30"), false, DEFAULTS);
    }

    private static SchoolDay with(int opens, int remind, int closes, String start, String end) {
        SchoolDay base = day("00:00", null);
        return new SchoolDay(base.assignment(), DAY, at(start), at(end), false, new SchoolDay.Times(opens, remind, closes));
    }

    private final SchoolDay day = day("00:00", null);

    @Test
    void inIsOpenFromAnHourBeforeUntilTheLastPeriodEnds() {
        assertThat(day.open(IN, at("12:59:59"))).isFalse();
        assertThat(day.open(IN, at("13:00:00"))).isTrue();
        assertThat(day.open(IN, at("15:30:00"))).isTrue();
        assertThat(day.open(IN, at("15:30:01"))).isFalse();
    }

    @Test
    void outIsOpenForAnHourFromTheEnd() {
        assertThat(day.open(OUT, at("15:29:59"))).isFalse();
        assertThat(day.open(OUT, at("15:30:00"))).isTrue();
        assertThat(day.open(OUT, at("16:30:00"))).isTrue();
        assertThat(day.open(OUT, at("16:30:01"))).isFalse();
    }

    @Test
    void lateIsCountedInWholeMinutes() {
        assertThat(day.lateMinutes(at("13:30:00"))).isZero();
        assertThat(day.lateMinutes(at("14:00:59"))).isZero();
        assertThat(day.lateMinutes(at("14:01:00"))).isEqualTo(1);
        assertThat(day.lateMinutes(at("15:30:00"))).isEqualTo(90);
    }

    @Test
    void theInReminderStartsHalfAnHourBeforeAndEndsWithThePeriods() {
        assertThat(day.due(false, false, at("13:29:59"))).isEmpty();
        assertThat(day.due(false, false, at("13:30:00"))).contains(IN);
        assertThat(day.due(false, false, at("15:29:59"))).contains(IN);
        assertThat(day.due(false, false, at("15:30:00"))).isEmpty();
        assertThat(day.due(true, false, at("14:00"))).isEmpty();
        assertThat(day.expiry(IN)).isEqualTo(at("15:30"));
    }

    @Test
    void theOutReminderIsOnlyForSomeoneWhoPunchedIn() {
        assertThat(day.due(true, false, at("15:29:59"))).isEmpty();
        assertThat(day.due(true, false, at("15:30:00"))).contains(OUT);
        assertThat(day.due(false, false, at("15:40"))).isEmpty();
        assertThat(day.due(true, true, at("15:40"))).isEmpty();
        assertThat(day.due(true, false, at("16:30:01"))).isEmpty();
        assertThat(day.expiry(OUT)).isEqualTo(at("16:30"));
    }

    @Test
    void aSideIsAskedForOnlyIfItClosesAfterTheAssignmentWasMadeAndBeforeItStopped() {
        assertThat(day.requires(IN)).isTrue();
        assertThat(day.requires(OUT)).isTrue();
        assertThat(day("15:40", null).requires(IN)).isFalse();
        assertThat(day("15:40", null).requires(OUT)).isTrue();
        assertThat(day("00:00", "15:00").requires(IN)).isFalse();
        assertThat(day("00:00", "15:00").requires(OUT)).isFalse();
        assertThat(day("00:00", "15:45").requires(IN)).isTrue();
        assertThat(day("00:00", "15:45").requires(OUT)).isFalse();
        assertThat(day("00:00", "16:35").requires(OUT)).isTrue();
    }

    @Test
    void theSettingsMoveEveryLimit() {
        SchoolDay wide = with(240, 45, 5, "14:00", "15:30");
        assertThat(wide.open(IN, at("09:59:59"))).isFalse();
        assertThat(wide.open(IN, at("10:00:00"))).isTrue();
        assertThat(wide.due(false, false, at("13:14:59"))).isEmpty();
        assertThat(wide.due(false, false, at("13:15:00"))).contains(IN);
        assertThat(wide.expiry(IN)).isEqualTo(at("15:30"));
        assertThat(with(240, 240, 60, "14:00", "17:00").expiry(IN)).isEqualTo(at("15:30"));
        assertThat(wide.open(OUT, at("15:35:00"))).isTrue();
        assertThat(wide.open(OUT, at("15:35:01"))).isFalse();
    }

    @Test
    void aReminderOfZeroComesWithTheFirstPeriod() {
        SchoolDay atStart = with(5, 0, 60, "14:00", "15:30");
        assertThat(atStart.open(IN, at("13:55:00"))).isTrue();
        assertThat(atStart.due(false, false, at("13:59:59"))).isEmpty();
        assertThat(atStart.due(false, false, at("14:00:00"))).contains(IN);
    }

    @Test
    void theWindowsStayInsideTheDay() {
        SchoolDay late = with(240, 240, 240, "02:00", "22:00");
        assertThat(late.opens(IN)).isEqualTo(at("00:00"));
        assertThat(late.closes(OUT)).isEqualTo(at("23:59:59"));
        assertThat(late.due(false, false, at("00:00"))).contains(IN);
    }
}
