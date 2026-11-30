package com.erg.ergspringboot.ams.web;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.platform.graphql.ratelimit.LocalEmergencyRateLimitCounter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Fixed one minute window per client address for the public QR page, on the repo's in-process counter (one counter per
 * server instance; the address is hashed before it becomes a key, so no address is held in memory or logs).
 */
@Component
class QrRateLimit {

    private static final long WINDOW_SECONDS = 60;

    private final LocalEmergencyRateLimitCounter counter = new LocalEmergencyRateLimitCounter();
    private final int perMinute;
    private final Clock clock;

    @Autowired
    QrRateLimit(@Value("${erg.ams.public-qr.per-minute:60}") int perMinute, Clock clock) {
        this.perMinute = Math.max(1, perMinute);
        this.clock = clock;
    }

    void check(String clientAddress) {
        long window = clock.instant().getEpochSecond() / WINDOW_SECONDS;
        String key = "ams-qr:" + window + ":" + hash(clientAddress == null ? "unknown" : clientAddress);
        Instant end = Instant.ofEpochSecond((window + 1) * WINDOW_SECONDS);
        if (!counter.increment(key, perMinute, end).incrementApplied()) {
            throw new AmsException(HttpStatus.TOO_MANY_REQUESTS, "AMS_RATE_LIMITED", "Quét quá nhanh, vui lòng thử lại sau ít phút");
        }
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)), 0, 12);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
