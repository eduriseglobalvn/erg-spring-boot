package com.erg.ergspringboot.auth.internal.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeferredLoginAuditTest {

    @Test
    void aWriteAskedForDuringTheLoginRunsOnlyAfterItReturned() {
        List<String> order = new ArrayList<>();
        String result = DeferredLoginAudit.around(() -> {
            DeferredLoginAudit.write(() -> order.add("audit"));
            order.add("login done");
            return "session";
        });
        assertThat(result).isEqualTo("session");
        assertThat(order).containsExactly("login done", "audit");
    }

    @Test
    void aRefusedLoginStillLeavesItsAuditAndTheRefusalReachesTheCaller() {
        List<String> order = new ArrayList<>();
        assertThatThrownBy(() -> DeferredLoginAudit.around(() -> {
            DeferredLoginAudit.write(() -> order.add("audit"));
            throw new IllegalStateException("refused");
        })).isInstanceOf(IllegalStateException.class).hasMessage("refused");
        assertThat(order).containsExactly("audit");
    }

    @Test
    void aFailingAuditWriteDoesNotBreakTheLoginOrTheWritesAfterIt() {
        List<String> order = new ArrayList<>();
        String result = DeferredLoginAudit.around(() -> {
            DeferredLoginAudit.write(() -> { throw new IllegalStateException("outbox down"); });
            DeferredLoginAudit.write(() -> order.add("second"));
            return "session";
        });
        assertThat(result).isEqualTo("session");
        assertThat(order).containsExactly("second");
    }

    @Test
    void outsideALoginTheWriteRunsAtOnceAndNothingLeaksToTheNextLoginOnTheThread() {
        List<String> order = new ArrayList<>();
        DeferredLoginAudit.write(() -> order.add("now"));
        assertThat(order).containsExactly("now");
        DeferredLoginAudit.around(() -> "first login");
        DeferredLoginAudit.write(() -> order.add("still at once"));
        assertThat(order).containsExactly("now", "still at once");
    }

    @Test
    void aWriteAskedForByAnotherWriteWaitsForThatOneToEnd() {
        List<String> order = new ArrayList<>();
        DeferredLoginAudit.around(() -> {
            DeferredLoginAudit.write(() -> {
                DeferredLoginAudit.write(() -> order.add("audit row"));
                order.add("failure row committed");
            });
            return "refused";
        });
        assertThat(order).containsExactly("failure row committed", "audit row");
    }
}
