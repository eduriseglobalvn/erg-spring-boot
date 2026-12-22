package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.platform.security.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Who has an inbox open (one count per socket), and the stored {@code hide_presence} / {@code last_seen_at}.
 * {@link #isOnline} is the truth, hidden or not; whoever shows it to other people filters on {@link Settings#hidden}.
 *
 * <p>shortcut: presence và subscriber chỉ sống trong 1 JVM (như RealtimeHub), nhiều instance backend thì thêm Redis pub/sub sau publish.
 */
@Component
public class ChatPresenceRegistry {

    private static final Logger LOG = LoggerFactory.getLogger(ChatPresenceRegistry.class);

    record Settings(boolean hidden, Instant lastSeenAt) { }

    private record Key(String tenantId, String userId) { }

    private final Map<Key, Integer> sockets = new ConcurrentHashMap<>();
    private final JdbcTemplate jdbc;
    private final TransactionTemplate writes;
    private final Clock clock;

    @Autowired // two constructors: Spring needs to be told which one
    public ChatPresenceRegistry(JdbcTemplate jdbc,
            @Qualifier("postgresTransactionManager") PlatformTransactionManager transactions) {
        this(jdbc, transactions, Clock.systemUTC());
    }

    ChatPresenceRegistry(JdbcTemplate jdbc, PlatformTransactionManager transactions, Clock clock) {
        this.jdbc = jdbc;
        this.writes = new TransactionTemplate(transactions);
        // Logout closes sockets in afterCommit: joining that finished transaction would never commit.
        writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** True when this is the user's first socket. */
    public boolean join(String tenantId, String userId) {
        return sockets.merge(new Key(tenantId, userId), 1, Integer::sum) == 1;
    }

    /** True when the user's last socket is gone; {@code last_seen_at} is then stored. */
    public boolean leave(String tenantId, String userId) {
        Key key = new Key(tenantId, userId);
        boolean[] last = {false};
        sockets.computeIfPresent(key, (k, count) -> {
            if (count > 1) return count - 1;
            last[0] = true;
            return null;
        });
        if (last[0]) {
            try {
                saveLastSeen(tenantId, userId);
            } catch (RuntimeException failure) {
                LOG.warn("last_seen_at not saved: {}", failure.toString());
            }
        }
        return last[0];
    }

    public boolean isOnline(String tenantId, String userId) {
        return sockets.containsKey(new Key(tenantId, userId));
    }

    /** One entry per asked user, also for those without a row. */
    Map<String, Settings> settings(String tenantId, Collection<String> userIds) {
        Map<String, Settings> found = new HashMap<>();
        if (userIds.isEmpty()) return found;
        userIds.forEach(id -> found.put(id, new Settings(false, null)));
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, "", "elearning"))) {
            new NamedParameterJdbcTemplate(jdbc).query("select user_id, hide_presence, last_seen_at"
                    + " from chat_user_settings where tenant_id = :tenantId and user_id in (:ids)",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("ids", userIds), rs -> {
                        Timestamp seen = rs.getTimestamp("last_seen_at");
                        found.put(rs.getString("user_id"), new Settings(rs.getBoolean("hide_presence"),
                                seen == null ? null : seen.toInstant()));
                    });
        }
        return found;
    }

    /** In a transaction: the pool does not auto-commit, and socket threads have none. */
    void saveLastSeen(String tenantId, String userId) {
        try (TenantContext.Scope ignored = TenantContext.scope(TenantContext.of(tenantId, userId, "elearning"))) {
            writes.executeWithoutResult(status -> jdbc.update("""
                    insert into chat_user_settings (tenant_id, user_id, last_seen_at) values (?, ?, ?)
                    on conflict (tenant_id, user_id) do update set last_seen_at = excluded.last_seen_at
                    """, tenantId, userId, Timestamp.from(clock.instant())));
        }
    }
}
