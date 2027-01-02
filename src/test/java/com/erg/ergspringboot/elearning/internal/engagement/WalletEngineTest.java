package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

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
    void handInsStopAtTheDailyCap() {
        assertThat(WalletEngine.capped(33, 0)).isEqualTo(33);
        assertThat(WalletEngine.capped(33, 90)).isEqualTo(10);
        assertThat(WalletEngine.capped(33, 100)).isZero();
    }

    /** The history told "0 xu" for all of these alike (erg-system#338). */
    @Test
    void aHandInWithoutCoinsSaysWhy() {
        assertThat(WalletEngine.zeroReason("EARN", 0, 0, null, 0)).isEqualTo("NO_CORRECT");
        assertThat(WalletEngine.zeroReason("EARN", 0, 6, null, 40)).isEqualTo("RUSHED");
        assertThat(WalletEngine.zeroReason("EARN", 0, 6, null, 100)).isEqualTo("DAILY_CAP");
        assertThat(WalletEngine.zeroReason("REDO", 0, 6, 6, 100)).isEqualTo("NOT_BETTER");
        assertThat(WalletEngine.zeroReason("PRACTICE", 0, 8, 6, 100)).isEqualTo("DAILY_CAP");
        assertThat(WalletEngine.zeroReason("EARN", 15, 6, null, 15)).isNull();
        assertThat(WalletEngine.zeroReason("STREAK", 0, 7, null, 0)).isNull();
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
