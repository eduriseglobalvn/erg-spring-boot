package com.erg.ergspringboot.platform.concurrency;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Turns for heavy reads. Requests run on virtual threads, so nothing else stops one screen from taking every pooled
 * connection (29/12/2026: 40 of 40 at 26% CPU). A turn is taken before any transaction opens, so waiting holds no connection.
 */
@Component
public class HeavyReadGate {

    /** Held while the read runs; closing twice gives the turn back once. */
    public interface Turn extends AutoCloseable {
        @Override
        void close();
    }

    private final HeavyReadProperties properties;
    private final MeterRegistry meters;
    private final Semaphore total;
    // An entry idle this long has no turn out: no request lives for ten minutes.
    private final Cache<String, Semaphore> accounts = Caffeine.newBuilder().expireAfterAccess(Duration.ofMinutes(10)).build();
    private final AtomicInteger waiting = new AtomicInteger();

    @Autowired
    public HeavyReadGate(HeavyReadProperties properties, ObjectProvider<MeterRegistry> meters) {
        this(properties, meters.getIfAvailable());
    }

    public HeavyReadGate(HeavyReadProperties properties, MeterRegistry meters) {
        this.properties = properties;
        this.meters = meters;
        this.total = new Semaphore(properties.getTotal(), true);
        if (meters != null) {
            Gauge.builder("erg.heavy.read.active", total, s -> properties.getTotal() - s.availablePermits()).register(meters);
            Gauge.builder("erg.heavy.read.waiting", waiting, AtomicInteger::get).register(meters);
        }
    }

    /** A turn for this account, or null when none came free within the wait. */
    public Turn enter(String account) {
        if (!properties.isEnabled()) return () -> { };
        Semaphore own = accounts.get(account, key -> new Semaphore(properties.getPerAccount(), true));
        long deadline = System.nanoTime() + properties.getMaxWait().toNanos();
        waiting.incrementAndGet();
        try {
            // The account first: one that is over its share queues on itself, not in the shared line.
            if (!own.tryAcquire(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) return refused("account");
            boolean entered = false;
            try {
                entered = total.tryAcquire(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            } finally {
                if (!entered) own.release();
            }
            if (!entered) return refused("total");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            waiting.decrementAndGet();
        }
        AtomicBoolean open = new AtomicBoolean(true);
        return () -> {
            if (!open.getAndSet(false)) return;
            total.release();
            own.release();
        };
    }

    private Turn refused(String limit) {
        if (meters != null) meters.counter("erg.heavy.read.rejected", "limit", limit).increment();
        return null;
    }
}
