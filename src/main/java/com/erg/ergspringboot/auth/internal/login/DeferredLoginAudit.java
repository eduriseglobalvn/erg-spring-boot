package com.erg.ergspringboot.auth.internal.login;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Holds the audit writes of one login until its transaction has given its connection back.
 *
 * <p>The audit outbox writes in its own transaction ({@code REQUIRES_NEW}). Called inside the login transaction
 * it needed a second pooled connection while the login kept the first: in a 1,000-login minute the logins held
 * most of the pool and waited on each other for up to 5 s each, and every other request timed out with them.
 * {@code afterCommit} would not help: Spring still holds the connection there.
 */
final class DeferredLoginAudit {
    private static final Logger log = LoggerFactory.getLogger(DeferredLoginAudit.class);
    private static final ThreadLocal<List<Runnable>> PENDING = new ThreadLocal<>();

    private DeferredLoginAudit() {
    }

    /** Runs {@code login}; audit writes it asked for run after it returned or threw, in order. */
    static <T> T around(Supplier<T> login) {
        if (PENDING.get() != null) {
            return login.get();
        }
        List<Runnable> writes = new ArrayList<>();
        PENDING.set(writes);
        try {
            return login.get();
        } finally {
            try {
                // By index: a write may ask for another (the failure row asks for its audit row), which then waits
                // for that write's own transaction to end.
                for (int next = 0; next < writes.size(); next++) {
                    try {
                        writes.get(next).run();
                    } catch (RuntimeException failure) {
                        // Same rule as AuditOutboxWriter: a lost row must not turn a finished login into an error.
                        log.error("Login audit could not be stored", failure);
                    }
                }
            } finally {
                PENDING.remove();
            }
        }
    }

    /** At once outside {@link #around}; otherwise when the login has let go of its connection. */
    static void write(Runnable write) {
        List<Runnable> writes = PENDING.get();
        if (writes == null) {
            write.run();
        } else {
            writes.add(write);
        }
    }
}
