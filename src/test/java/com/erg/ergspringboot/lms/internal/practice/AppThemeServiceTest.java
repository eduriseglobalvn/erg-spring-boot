package com.erg.ergspringboot.lms.internal.practice;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppThemeDetail;
import com.erg.ergspringboot.lms.internal.practice.AppThemeDtos.AppTheme;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which holiday look holds a date: yearly ranges, the wrap over New Year, priority and the disabled switch. */
class AppThemeServiceTest {

    private static final List<String> COLORS = List.of("#000000", "#111111", "#222222");
    private static final AppThemeDetail NEW_YEAR = theme("NEW_YEAR", "2026-12-28", "2027-01-03", true, true, 0);
    private static final AppThemeDetail CHRISTMAS = theme("CHRISTMAS", "2027-12-10", "2027-12-27", true, true, 0);
    private static final AppThemeDetail TET = theme("TET_2027", "2027-01-30", "2027-02-12", false, true, 10);

    @Test
    void aYearlyLookMatchesEveryYearAndWrapsOverNewYear() {
        List<AppThemeDetail> all = List.of(NEW_YEAR, CHRISTMAS, TET);
        assertThat(pick(all, "2026-12-27")).isEqualTo("CHRISTMAS 2026-12-10..2026-12-27");
        assertThat(pick(all, "2026-12-28")).isEqualTo("NEW_YEAR 2026-12-28..2027-01-03");
        assertThat(pick(all, "2040-12-31")).isEqualTo("NEW_YEAR 2040-12-28..2041-01-03");
        assertThat(pick(all, "2041-01-01")).isEqualTo("NEW_YEAR 2040-12-28..2041-01-03");
        assertThat(pick(all, "2041-01-03")).isEqualTo("NEW_YEAR 2040-12-28..2041-01-03");
        assertThat(pick(all, "2041-01-04")).isNull();
        assertThat(pick(all, "2027-12-09")).isNull();
    }

    @Test
    void aDatedLookMatchesOnlyItsOwnYear() {
        List<AppThemeDetail> all = List.of(NEW_YEAR, TET);
        assertThat(pick(all, "2027-01-29")).isNull();
        assertThat(pick(all, "2027-01-30")).isEqualTo("TET_2027 2027-01-30..2027-02-12");
        assertThat(pick(all, "2027-02-12")).isEqualTo("TET_2027 2027-01-30..2027-02-12");
        assertThat(pick(all, "2027-02-13")).isNull();
        assertThat(pick(all, "2028-02-01")).isNull();
    }

    @Test
    void overlapsGoToTheHigherPriorityThenTheDatedLookAndDisabledOnesNeverShow() {
        AppThemeDetail earlyTet = theme("TET_EARLY", "2027-01-01", "2027-01-10", false, true, 10);
        AppThemeDetail datedSamePriority = theme("A_DATED", "2027-01-01", "2027-01-02", false, true, 0);
        assertThat(pick(List.of(NEW_YEAR, earlyTet), "2027-01-02")).startsWith("TET_EARLY");
        assertThat(pick(List.of(NEW_YEAR, datedSamePriority), "2027-01-02")).startsWith("A_DATED");
        AppThemeDetail off = theme("TET_EARLY", "2027-01-01", "2027-01-10", false, false, 10);
        assertThat(pick(List.of(NEW_YEAR, off), "2027-01-02")).startsWith("NEW_YEAR");
    }

    private static String pick(List<AppThemeDetail> all, String day) {
        AppTheme theme = AppThemeService.pick(all, LocalDate.parse(day));
        return theme == null ? null : theme.code() + " " + theme.startDate() + ".." + theme.endDate();
    }

    private static AppThemeDetail theme(String code, String start, String end, boolean yearly, boolean enabled, int priority) {
        return new AppThemeDetail("id-" + code, code, code, "hello", "star", COLORS, start, end, yearly, enabled, priority);
    }
}
