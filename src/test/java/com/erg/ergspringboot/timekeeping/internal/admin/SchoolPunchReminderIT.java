package com.erg.ergspringboot.timekeeping.internal.admin;

import static com.erg.ergspringboot.timekeeping.PunchDirection.IN;
import static com.erg.ergspringboot.timekeeping.PunchDirection.OUT;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The reminder job: who is reminded, when, and how long the push lives. */
class SchoolPunchReminderIT extends SchoolPunchITBase {

    @Test
    void theJobDoesNotReadTheTimetableWhileNoWindowCanBeOpen() {
        assign();
        at(THU, "03:00");
        org.mockito.Mockito.clearInvocations(timetable);

        job.remindDue();

        org.mockito.Mockito.verifyNoInteractions(timetable);
    }

    @Test
    void remindsInOnceThenOutOnlyWhoPunchedIn() {
        assign();
        at(THU, "13:25");
        assertThat(sent()).isEmpty();

        at(THU, "13:30");
        assertThat(sent()).singleElement().satisfies(r -> {
            assertThat(r.idempotencyKey()).isEqualTo("tk-school-in:" + u + ":" + a + ":2026-11-12");
            assertThat(r.eventType()).isEqualTo("TIMEKEEPING_PUNCH_REMINDER");
            assertThat(r.title()).isEqualTo("Bạn chưa chấm vào tại trường");
            assertThat(r.actionUrl()).isEqualTo("/teacher/timekeeping#tai-truong-" + a);
            assertThat(r.userIds()).containsExactly(u);
            assertThat(r.data().get("pushExpiresAt")).isEqualTo(instant(THU, "15:30").toString());
        });

        at(THU, "15:35");
        assertThat(sent()).isEmpty();

        at(THU, "14:00");
        punch(IN);
        assertThat(sent()).isEmpty();
        at(THU, "15:35");
        assertThat(sent()).singleElement().satisfies(r -> {
            assertThat(r.idempotencyKey()).isEqualTo("tk-school-out:" + u + ":" + a + ":2026-11-12");
            assertThat(r.title()).isEqualTo("Bạn chưa chấm ra tại trường");
            assertThat(r.actionUrl()).isEqualTo("/teacher/timekeeping#tai-truong-" + a);
        });
        punch(OUT);
        assertThat(sent()).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {30, 120, 240})
    void theInReminderLastsNinetyMinutesIntoTheFirstPeriodWhateverItsStart(int remind) {
        events.clear();
        events.add(period(u, a, THU, "14:00", "16:30", 6, 2));
        assign();
        saveTimes(240, remind, null);
        java.time.Instant starts = instant(THU, "14:00").minus(java.time.Duration.ofMinutes(remind));

        setClock(clock, starts);
        assertThat(today().getFirst().reminder()).isEqualTo(IN);
        assertThat(sent()).singleElement().satisfies(
                r -> assertThat(r.data().get("pushExpiresAt")).isEqualTo(instant(THU, "15:30").toString()));
        at(THU, "15:29");
        assertThat(today().getFirst().reminder()).isEqualTo(IN);
        assertThat(sent()).hasSize(1);
        at(THU, "15:30");
        assertThat(today().getFirst().reminder()).isNull();
        assertThat(sent()).isEmpty();
    }
}
