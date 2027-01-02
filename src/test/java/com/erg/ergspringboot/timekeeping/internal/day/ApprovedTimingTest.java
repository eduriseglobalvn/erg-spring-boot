package com.erg.ergspringboot.timekeeping.internal.day;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.timekeeping.ExplanationReason;
import com.erg.ergspringboot.timekeeping.RequestType;
import com.erg.ergspringboot.timekeeping.TimingExcuse;
import com.erg.ergspringboot.timekeeping.persistence.TkDay;
import com.erg.ergspringboot.timekeeping.persistence.TkRequest;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class ApprovedTimingTest {

    private static final LocalDate DATE = LocalDate.of(2027, 1, 2);

    @Test
    void aDayIsExcusedOnlyWhenEverySideIsApproved() {
        ApprovedTiming late = new ApprovedTiming(List.of(explanation("u", DATE, true, false)));
        assertThat(late.excuse(day("u", 61, 0))).isEqualTo(TimingExcuse.LATE);
        assertThat(late.countsLate(day("u", 61, 0))).isFalse();
        // the early leave came after the approval and nobody explained it: still a late / early day, but not "đi muộn"
        assertThat(late.excuse(day("u", 61, 20))).isNull();
        assertThat(late.countsLate(day("u", 61, 20))).isFalse();

        ApprovedTiming early = new ApprovedTiming(List.of(explanation("u", DATE, false, true)));
        assertThat(early.excuse(day("u", 0, 20))).isEqualTo(TimingExcuse.EARLY);
        assertThat(early.excuse(day("u", 61, 20))).isNull();
        assertThat(early.countsLate(day("u", 61, 20))).isTrue();

        ApprovedTiming twoRequests = new ApprovedTiming(
                List.of(explanation("u", DATE, true, false), explanation("u", DATE, false, true)));
        assertThat(twoRequests.excuse(day("u", 61, 20))).isEqualTo(TimingExcuse.BOTH);
    }

    @Test
    void nothingElseExcusesALateDay() {
        TkRequest missingPunch = explanation("u", DATE, true, false);
        missingPunch.setExplanationReason(ExplanationReason.FORGOT);
        ApprovedTiming timing = new ApprovedTiming(List.of(missingPunch, explanation("other", DATE, true, false),
                explanation("u", DATE.minusDays(1), true, false)));

        assertThat(timing.countsLate(day("u", 61, 0))).isTrue();
        assertThat(timing.excuse(day("u", 61, 0))).isNull();
        assertThat(timing.excuse(day("other", 0, 0))).isNull(); // corrected to an on-time arrival since
    }

    private static TkDay day(String user, int late, int early) {
        TkDay day = new TkDay();
        day.setUserId(user);
        day.setWorkDate(DATE);
        day.setLateMinutes(late);
        day.setEarlyMinutes(early);
        return day;
    }

    private static TkRequest explanation(String user, LocalDate date, boolean late, boolean early) {
        TkRequest r = new TkRequest();
        r.setType(RequestType.EXPLANATION);
        r.setUserId(user);
        r.setWorkDate(date);
        if (late) r.setProposedIn(LocalTime.of(8, 31));
        if (early) r.setProposedOut(LocalTime.of(16, 40));
        return r;
    }
}
