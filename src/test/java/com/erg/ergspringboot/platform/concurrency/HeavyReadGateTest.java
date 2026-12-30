package com.erg.ergspringboot.platform.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class HeavyReadGateTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private HeavyReadGate gate(int total, int perAccount, Duration wait) {
        HeavyReadProperties properties = new HeavyReadProperties();
        properties.setTotal(total);
        properties.setPerAccount(perAccount);
        properties.setMaxWait(wait);
        return new HeavyReadGate(properties, meters);
    }

    @Test
    void aHundredReadsAtOnceNeverRunMoreThanTheLimitAndAllFinish() throws Exception {
        HeavyReadGate gate = gate(12, 4, Duration.ofSeconds(20));
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        List<Future<Boolean>> reads = new ArrayList<>();
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 100; i++) {
                String account = "teacher-" + i % 10;
                reads.add(threads.submit(() -> {
                    try (HeavyReadGate.Turn turn = gate.enter(account)) {
                        if (turn == null) return false;
                        most.accumulateAndGet(running.incrementAndGet(), Math::max);
                        Thread.sleep(5);
                        running.decrementAndGet();
                        return true;
                    }
                }));
            }
            for (Future<Boolean> read : reads) assertThat(read.get(30, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(most.get()).isBetween(2, 12);
        assertThat(meters.get("erg.heavy.read.active").gauge().value()).isZero();
        assertThat(meters.get("erg.heavy.read.waiting").gauge().value()).isZero();
    }

    @Test
    void oneAccountOverItsShareIsRefusedWhileOthersStillGetIn() {
        HeavyReadGate gate = gate(3, 2, Duration.ofMillis(20));
        HeavyReadGate.Turn first = gate.enter("a");
        HeavyReadGate.Turn second = gate.enter("a");
        assertThat(gate.enter("a")).isNull();
        HeavyReadGate.Turn other = gate.enter("b");
        assertThat(other).isNotNull();
        assertThat(gate.enter("c")).as("the shared limit").isNull();
        assertThat(meters.get("erg.heavy.read.rejected").tag("limit", "account").counter().count()).isEqualTo(1);
        assertThat(meters.get("erg.heavy.read.rejected").tag("limit", "total").counter().count()).isEqualTo(1);

        first.close();
        first.close();
        assertThat(gate.enter("c")).as("a turn given back once").isNotNull();
        assertThat(gate.enter("d")).isNull();
        second.close();
        other.close();
        assertThat(meters.get("erg.heavy.read.active").gauge().value()).isEqualTo(1);
    }
}
