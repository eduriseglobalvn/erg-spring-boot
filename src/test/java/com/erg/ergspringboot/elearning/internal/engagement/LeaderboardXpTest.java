package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.LeaderboardXp.Period;
import com.erg.ergspringboot.elearning.internal.engagement.LeaderboardXp.Window;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class LeaderboardXpTest {

    private static ZonedDateTime vn(int year, int month, int day, int hour) {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, LeaderboardXp.ZONE);
    }

    @Test
    void weekRunsMondayToMondayInVietnamTime() {
        // Sunday 23:30 UTC is already Monday 06:30 in Vietnam.
        Window week = LeaderboardXp.window(Period.WEEK, ZonedDateTime.parse("2026-11-15T23:30:00Z"));
        assertThat(week.start()).isEqualTo(vn(2026, 11, 16, 0));
        assertThat(week.end()).isEqualTo(vn(2026, 11, 23, 0));
        assertThat(week.previous(Period.WEEK).start()).isEqualTo(vn(2026, 11, 9, 0));
    }

    @Test
    void monthAndTermsFollowTheSchoolYear() {
        assertThat(LeaderboardXp.window(Period.MONTH, vn(2026, 11, 12, 9)).start()).isEqualTo(vn(2026, 11, 1, 0));
        Window termOne = LeaderboardXp.window(Period.TERM, vn(2026, 11, 12, 9));
        assertThat(termOne.start()).isEqualTo(vn(2026, 9, 1, 0));
        assertThat(termOne.end()).isEqualTo(vn(2027, 1, 16, 0));
        Window termTwo = LeaderboardXp.window(Period.TERM, vn(2027, 3, 2, 9));
        assertThat(termTwo.start()).isEqualTo(vn(2027, 1, 16, 0));
        assertThat(termTwo.end()).isEqualTo(vn(2027, 9, 1, 0));
        assertThat(termTwo.previous(Period.TERM)).isEqualTo(termOne);
        assertThat(LeaderboardXp.window(Period.TERM, vn(2027, 1, 10, 9))).isEqualTo(termOne);
    }

    @Test
    void theMostAHandInCanEarnIsTheRankLedgersMaximum() {
        assertThat(LeaderboardXp.maxHandInXp(161, true)).isEqualTo(2 * 161 + 30 + 20); // the topic, its bonus from 90%, speed, on time
        assertThat(LeaderboardXp.maxHandInXp(161, false)).isEqualTo(2 * 161 + 30);
    }

    @Test
    void courseIsTheSchoolYearFromSeptember() {
        Window autumn = LeaderboardXp.window(Period.COURSE, vn(2026, 11, 12, 9));
        assertThat(autumn.start()).isEqualTo(vn(2026, 9, 1, 0));
        assertThat(autumn.end()).isEqualTo(vn(2027, 9, 1, 0));
        Window spring = LeaderboardXp.window(Period.COURSE, vn(2027, 3, 3, 9));
        assertThat(spring.start()).isEqualTo(vn(2026, 9, 1, 0));
        assertThat(LeaderboardXp.window(Period.COURSE, vn(2027, 8, 31, 23)).end()).isEqualTo(vn(2027, 9, 1, 0));
    }
}
