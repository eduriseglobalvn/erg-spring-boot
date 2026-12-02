package com.erg.ergspringboot.lms.internal.attempt;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The counting rules behind "mở N lần" and "rời tab N lần" on the teacher's live view. */
class AttemptActivityTest {

    private static final Instant T0 = Instant.parse("2026-12-01T01:00:00Z");

    @Test
    void aSocketDroppedWhileAwayEndsTheLeaveWhenTheSamePageComesBackVisible() {
        AttemptActivity activity = new AttemptActivity("att-1", "tenant-a", "asg-1", "stu-1");
        activity.opened("load-1", false, T0);
        activity.visibility(true, T0.plusSeconds(10));
        activity.closed(false, T0.plusSeconds(20));

        activity.opened("load-1", false, T0.plusSeconds(70));

        assertThat(activity.opens()).isEqualTo(1);
        assertThat(activity.tabLeaves()).isEqualTo(1);
        assertThat(activity.awayMs()).isEqualTo(60_000);
        assertThat(activity.hiddenSince()).isNull();
    }

    @Test
    void anOldPlayerWithoutOpenIdCountsEveryJoin() {
        AttemptActivity activity = new AttemptActivity("att-1", "tenant-a", "asg-1", "stu-1");
        activity.opened(null, false, T0);
        activity.opened(null, false, T0.plusSeconds(1));

        assertThat(activity.opens()).isEqualTo(2);
    }

    @Test
    void onlyChangedAnsweredMarksAreLoggedWithTheirPackageNumber() {
        AttemptActivity activity = new AttemptActivity("att-1", "tenant-a", "asg-1", "stu-1");
        activity.answered("c-w", T0);
        activity.added.clear();

        assertThat(activity.answered("c-w", T0.plusSeconds(1))).isFalse();
        activity.answered("cww", T0.plusSeconds(2));

        assertThat(activity.added).hasSize(1);
        assertThat(activity.added.getFirst()).containsEntry("t", "answer").containsEntry("q", 2).containsEntry("m", "w");
    }

    @Test
    void timeOnAQuestionCountsOnlyWhileTheTabIsVisibleAndStopsAtTheHandIn() {
        AttemptActivity activity = new AttemptActivity("att-1", "tenant-a", "asg-1", "stu-1");
        activity.opened("load-1", false, "tablet", T0);
        activity.focused("q-a", false, T0);
        activity.focused("q-b", false, T0.plusSeconds(30));
        activity.visibility(true, T0.plusSeconds(40));
        activity.visibility(false, T0.plusSeconds(100));
        activity.handedIn(T0.plusSeconds(105));

        assertThat(activity.questionMs(T0.plusSeconds(500))).containsExactly(
                org.assertj.core.api.Assertions.entry("q-a", 30_000L), org.assertj.core.api.Assertions.entry("q-b", 15_000L));
        assertThat(activity.focused("q-c", false, T0.plusSeconds(200))).isFalse();
        assertThat(activity.device()).isEqualTo("tablet");
    }

    @Test
    void theQuestionOnScreenIsCountedUpToNow() {
        AttemptActivity activity = new AttemptActivity("att-1", "tenant-a", "asg-1", "stu-1");
        activity.opened("load-1", false, T0);
        activity.focused("q-a", false, T0);

        assertThat(activity.focused("q-a", false, T0.plusSeconds(5))).isFalse();
        assertThat(activity.questionMs(T0.plusSeconds(12))).containsEntry("q-a", 12_000L);
        assertThat(activity.device()).isNull();
    }

    @Test
    void handInIsLoggedOnceAndEndsALeave() {
        AttemptActivity activity = new AttemptActivity("att-1", "tenant-a", "asg-1", "stu-1");
        activity.opened("load-1", true, T0);

        assertThat(activity.handedIn(T0.plusSeconds(5))).isTrue();
        assertThat(activity.handedIn(T0.plusSeconds(6))).isFalse();
        assertThat(activity.hiddenSince()).isNull();
        assertThat(activity.added).extracting(entry -> entry.get("t")).containsExactly("open", "hide", "submit");
    }
}
