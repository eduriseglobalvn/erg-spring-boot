package com.erg.ergspringboot.auth.internal.login;

import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.platform.graphql.ratelimit.GraphQlRateLimitCounterRouter;
import com.erg.ergspringboot.platform.graphql.ratelimit.LocalEmergencyRateLimitCounter;
import com.erg.ergspringboot.platform.graphql.ratelimit.RateLimitCounterResult;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Multi-dimensional login limiter. Identifiers are SHA-256 hashed before entering counter keys. */
@Component
public class AuthLoginRateLimiter {
    private static final long WINDOW_MILLIS = 60_000L;
    private final ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter;
    private final LocalEmergencyRateLimitCounter localCounter = new LocalEmergencyRateLimitCounter();
    private final int sourceLimit;
    private final int accountLimit;
    private final int deviceLimit;
    private final boolean captureDebugKeys;
    private final boolean enabled;
    private final Set<String> debugKeys = new LinkedHashSet<>();

    @Autowired
    public AuthLoginRateLimiter(
            ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter,
            ErgAuthProperties properties) {
        this(redisCounter,
                properties.getLoginRateLimit().isEnabled(),
                properties.getLoginRateLimit().getSourcePerMinute(),
                properties.getLoginRateLimit().getAccountPerMinute(),
                properties.getLoginRateLimit().getDevicePerMinute(), false);
    }

    /** Compatibility constructor for focused unit tests and old embedders. */
    public AuthLoginRateLimiter(
            ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter,
            boolean enabled,
            int sourceLimit,
            int accountLimit,
            int deviceLimit) {
        this(redisCounter, enabled, sourceLimit, accountLimit, deviceLimit, false);
    }

    private AuthLoginRateLimiter(ObjectProvider<GraphQlRateLimitCounterRouter> redisCounter,
            boolean enabled, int sourceLimit, int accountLimit, int deviceLimit, boolean captureDebugKeys) {
        this.redisCounter = redisCounter;
        this.enabled = enabled;
        this.sourceLimit = Math.max(1, sourceLimit);
        this.accountLimit = Math.max(1, accountLimit);
        this.deviceLimit = Math.max(1, deviceLimit);
        this.captureDebugKeys = captureDebugKeys;
    }

    static AuthLoginRateLimiter localForTest(int sourceLimit, int accountLimit, int deviceLimit) {
        return new AuthLoginRateLimiter(null, true, sourceLimit, accountLimit, deviceLimit, true);
    }

    static AuthLoginRateLimiter withCounterForTest(ObjectProvider<GraphQlRateLimitCounterRouter> provider,
            int sourceLimit, int accountLimit, int deviceLimit) {
        return new AuthLoginRateLimiter(provider, true, sourceLimit, accountLimit, deviceLimit, false);
    }

    /** Applies every dimension at once; the account dimension is keyed by {@code identifier}. */
    public Decision allow(String identifier, AuthClientContext context) {
        Decision request = allowRequest(context);
        Decision account = allowAccount(identifier);
        return request.allowed() && account.allowed() ? request : request.allowed() ? account : request;
    }

    /**
     * Source-IP and device dimensions, checked before the account is looked up. The source dimension
     * only counts failed logins ({@link #recordFailedLogin}): a whole school shares one NAT address,
     * so counting every login blocked the 31st student of the minute even with the right password.
     */
    public Decision allowRequest(AuthClientContext context) {
        String device = context == null ? null : first(context.deviceFingerprint(), context.deviceId());
        // No device id: skip the dimension, a shared "unknown" bucket would throttle every such client together.
        boolean hasDevice = device != null && !device.isBlank();
        return check(windowStart -> current(key("source", context == null ? null : context.ipAddress(), windowStart))
                        < sourceLimit
                && (!hasDevice || increment(key("device", device, windowStart), deviceLimit, windowEnd(windowStart))));
    }

    /**
     * Account dimension. Callers pass the resolved user id when the account exists so that
     * username, email and case variants of the same person share one bucket.
     */
    public Decision allowAccount(String accountKey) {
        return check(windowStart -> increment(key("account", accountKey, windowStart), accountLimit,
                windowEnd(windowStart)));
    }

    /** Counts one wrong-password or locked-out attempt against the source address (password spraying across accounts). */
    public void recordFailedLogin(AuthClientContext context) {
        if (!enabled) return;
        long now = System.currentTimeMillis();
        long windowStart = now - now % WINDOW_MILLIS;
        try {
            increment(key("source", context == null ? null : context.ipAddress(), windowStart), sourceLimit,
                    windowEnd(windowStart));
        } catch (RuntimeException unavailable) {
            // The login already failed; a counter outage must not turn it into a server error.
        }
    }

    private Decision check(java.util.function.LongPredicate counters) {
        if (!enabled) return new Decision(true, 0);
        long now = System.currentTimeMillis();
        long windowStart = now - now % WINDOW_MILLIS;
        long retryAfter = Math.max(1, (windowStart + WINDOW_MILLIS - now + 999) / 1000);
        try {
            return counters.test(windowStart) ? new Decision(true, 0) : new Decision(false, retryAfter);
        } catch (RuntimeException unavailable) {
            return new Decision(false, retryAfter);
        }
    }

    private static Instant windowEnd(long windowStart) {
        return Instant.ofEpochMilli(windowStart + WINDOW_MILLIS);
    }

    Set<String> debugKeys() { return Set.copyOf(debugKeys); }

    private boolean increment(String key, long limit, Instant windowEnd) {
        if (captureDebugKeys) debugKeys.add(key);
        GraphQlRateLimitCounterRouter redis = redisCounter == null ? null : redisCounter.getIfAvailable();
        RateLimitCounterResult result = redis == null
                ? localCounter.increment(key, limit, windowEnd)
                : redis.increment(key, limit, windowEnd);
        return result.incrementApplied();
    }

    private long current(String key) {
        if (captureDebugKeys) debugKeys.add(key);
        GraphQlRateLimitCounterRouter redis = redisCounter == null ? null : redisCounter.getIfAvailable();
        return redis == null ? localCounter.current(key) : redis.current(key);
    }

    private String key(String dimension, String value, long windowStart) {
        return "erg:state:v1:auth-login-rate-limit:" + dimension + ":" + digest(value) + ":" + windowStart;
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(first(value, "unknown").getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is required", ex);
        }
    }

    private String first(String first, String fallback) {
        return first == null || first.isBlank() ? fallback : first.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {}
}
