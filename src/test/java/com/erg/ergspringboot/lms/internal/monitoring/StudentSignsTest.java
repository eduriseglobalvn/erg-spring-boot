package com.erg.ergspringboot.lms.internal.monitoring;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StudentSignsTest {

    private static final int LAST = 5;

    private final StudentSigns s = new StudentSigns(LAST + 1);

    private void work(int week, int given, int done, double percent) {
        s.given[week] = given;
        s.done[week] = done;
        s.practiceSum[week] = percent * done;
        s.practiceCount[week] = done;
    }

    @Test
    void oneAbsenceIsNeverTooManyButTwoOfEightLessonsAre() {
        for (int w = 2; w <= LAST; w++) s.turns[w] = 2;
        s.absent[LAST] = 1;
        assertThat(s.absencePercent(LAST)).isEqualTo(12.5);
        assertThat(s.absentOften(LAST)).isFalse();
        s.excused[3] = 1; // excused absences are missed lessons too
        assertThat(s.absentOften(LAST)).isTrue();
        // outside the four weeks it no longer counts
        s.excused[3] = 0;
        s.absent[1] = 2;
        assertThat(s.absentOften(LAST)).isFalse();
    }

    @Test
    void aWeekWithoutWorkNeitherCountsAsIdleNorBreaksTheRow() {
        work(LAST, 1, 0, 0);
        work(4, 0, 0, 0);
        work(3, 2, 0, 0);
        assertThat(s.idleWeeks(LAST)).isEqualTo(2);
        assertThat(s.idle(LAST)).isTrue();
        work(LAST, 2, 1, 70);
        assertThat(s.idleWeeks(LAST)).isZero();
    }

    @Test
    void attentionNeedsTwoSigns() {
        work(2, 1, 1, 40);
        work(4, 1, 0, 0);
        assertThat(s.lowScore(LAST)).isTrue();
        assertThat(s.needsAttention(LAST)).isFalse();
        work(LAST, 1, 0, 0);
        assertThat(s.signs(LAST)).isEqualTo(2);
        assertThat(s.needsAttention(LAST)).isTrue();
    }

    @Test
    void aStudentWithoutAnyRecordHasNoSign() {
        assertThat(s.absencePercent(LAST)).isNull();
        assertThat(s.recentAverage(LAST)).isNull();
        assertThat(s.signs(LAST)).isZero();
    }
}
