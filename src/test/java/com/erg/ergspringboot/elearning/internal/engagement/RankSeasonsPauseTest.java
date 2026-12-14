package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.elearning.internal.engagement.RankSeasons.Pause;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class RankSeasonsPauseTest {

    private static final Instant FROM = Instant.parse("2026-12-20T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-27T00:00:00Z");

    @Test
    void aClosedPauseCoversItsWindowOnly() {
        List<Pause> pauses = List.of(new Pause(FROM, TO));
        assertThat(RankSeasons.paused(pauses, FROM)).isTrue();
        assertThat(RankSeasons.paused(pauses, TO.minusSeconds(1))).isTrue();
        assertThat(RankSeasons.paused(pauses, TO)).isFalse();
        assertThat(RankSeasons.paused(pauses, FROM.minusSeconds(1))).isFalse();
    }

    @Test
    void anOpenPauseCoversEverythingAfterItStarts() {
        List<Pause> pauses = List.of(new Pause(FROM, null));
        assertThat(RankSeasons.paused(pauses, FROM.plusSeconds(86_400 * 365L))).isTrue();
        assertThat(RankSeasons.paused(List.of(), FROM)).isFalse();
    }

    @Test
    void aDayThePauseTouchesCountsAsPaused() {
        List<Pause> pauses = List.of(new Pause(FROM.plusSeconds(3600), TO));
        assertThat(RankSeasons.touches(pauses, FROM, FROM.plusSeconds(86_400))).isTrue();
        assertThat(RankSeasons.touches(pauses, TO, TO.plusSeconds(86_400))).isFalse();
        assertThat(RankSeasons.touches(pauses, FROM.minusSeconds(86_400), FROM)).isFalse();
    }
}
