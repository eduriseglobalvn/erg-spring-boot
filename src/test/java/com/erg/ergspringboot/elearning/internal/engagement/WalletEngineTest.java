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
    void aRedoEarnsOnlyTheCorrectAnswersAboveTheBestBefore() {
        assertThat(WalletEngine.redo(9, 7, false)).isEqualTo(4);
        assertThat(WalletEngine.redo(6, 7, false)).isZero();
        assertThat(WalletEngine.redo(9, 7, true)).isZero();
    }

    @Test
    void handInsStopAtTheDailyCap() {
        assertThat(WalletEngine.capped(33, 0)).isEqualTo(33);
        assertThat(WalletEngine.capped(33, 90)).isEqualTo(10);
        assertThat(WalletEngine.capped(33, 100)).isZero();
    }

    @Test
    void everyWearableHasOnePrice() {
        assertThat(WalletEngine.ITEMS.values()).allMatch(item -> (item.coins() > 0) != (item.gems() > 0));
    }
}
