package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class WalletEngineTest {

    @Test
    void aFirstHandInEarnsPerCorrectAnswerPlusOneScoreBonusAndTheEarlyBonus() {
        assertThat(WalletEngine.first(7, 7, false, false)).isEqualTo(14);
        assertThat(WalletEngine.first(8, 8, false, false)).isEqualTo(21); // +5 from 80%
        assertThat(WalletEngine.first(10, 10, true, false)).isEqualTo(33); // +10 at 100% (not +5 too) and +3 before the deadline
        assertThat(WalletEngine.first(3, 3, true, true)).isZero(); // rushed
    }

    @Test
    void aRedoThatBeatsTheBestEarnsNinetyPercentOfAFirstHandIn() {
        assertThat(WalletEngine.redo(9, 7, 9, false, false)).isEqualTo(21); // 0.9 * (18 + 5)
        assertThat(WalletEngine.redo(7, 7, 7, false, false)).isZero();
        assertThat(WalletEngine.redo(9, 7, 9, false, true)).isZero();
    }

    @Test
    void aGameWinPaysOneGemADayAndFiveAWeek() {
        LocalDate monday = LocalDate.of(2026, 12, 21);
        assertThat(WalletEngine.gameGem(monday, List.of())).isTrue();
        assertThat(WalletEngine.gameGem(monday, List.of(monday))).isFalse(); // one a day
        List<LocalDate> five = List.of(monday, monday.plusDays(1), monday.plusDays(2), monday.plusDays(3), monday.plusDays(4));
        assertThat(WalletEngine.gameGem(monday.plusDays(5), five)).isFalse(); // five a week
        assertThat(WalletEngine.gameGem(monday.plusDays(7), five)).isTrue(); // the next Monday starts again
    }

    @Test
    void handInsStopAtTheDailyCap() {
        assertThat(WalletEngine.capped(33, 0)).isEqualTo(33);
        assertThat(WalletEngine.capped(33, 90)).isEqualTo(10);
        assertThat(WalletEngine.capped(33, 100)).isZero();
    }

    @Test
    void aGemAtEverySeventhStreakDay() {
        assertThat(java.util.stream.IntStream.of(0, 6, 7, 8, 14, 20, 21).map(WalletEngine::streakGems).toArray())
                .containsExactly(0, 0, 1, 0, 1, 0, 1);
    }

    @Test
    void everyWearableHasOnePrice() {
        assertThat(WalletEngine.ITEMS.values()).allMatch(item -> (item.coins() > 0) != (item.gems() > 0));
    }
}
