package com.erg.ergspringboot.timekeeping.internal.punch;

import com.erg.ergspringboot.timekeeping.TimekeepingException;
import com.erg.ergspringboot.timekeeping.TimekeepingViews.PunchAttemptCommand;
import com.erg.ergspringboot.timekeeping.internal.schedule.WorkContextResolver;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchAttempt;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchAttemptRepository;
import com.erg.ergspringboot.timekeeping.persistence.TkPunchRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the taps on the punch button that never became a punch. The time is the device's word, so it changes no day; it
 * is what a teacher proposes from and what Phòng đào tạo looks at when correcting the day.
 */
@Service
public class PunchAttemptService {

    private static final Duration CLOCK_DRIFT = Duration.ofMinutes(10);
    private static final Duration KEEP_FOR = Duration.ofDays(31);
    private static final int MAX_PER_DAY = 20;
    private static final int MAX_REASON = 100;

    private final TkPunchAttemptRepository attempts;
    private final TkPunchRepository punches;
    private final Clock clock;

    PunchAttemptService(TkPunchAttemptRepository attempts, TkPunchRepository punches, Clock clock) {
        this.attempts = attempts;
        this.punches = punches;
        this.clock = clock;
    }

    @Transactional
    public void record(String tenantId, String userId, String key, PunchAttemptCommand command) {
        if (key == null || key.isBlank() || key.length() > PunchService.MAX_KEY_LENGTH) {
            throw bad("IDEMPOTENCY_KEY_REQUIRED", "Thiếu hoặc sai header Idempotency-Key");
        }
        if (command == null || command.direction() == null || command.tappedAt() == null) {
            throw bad("INVALID_PUNCH", "Thiếu hướng chấm hoặc giờ bấm");
        }
        Instant now = clock.instant();
        if (command.tappedAt().isAfter(now.plus(CLOCK_DRIFT)) || command.tappedAt().isBefore(now.minus(KEEP_FOR))) {
            throw bad("INVALID_PUNCH", "Giờ bấm không hợp lệ");
        }
        if (punches.findByTenantIdAndUserIdAndIdempotencyKey(tenantId, userId, key).isPresent()
                || attempts.existsByTenantIdAndUserIdAndIdempotencyKey(tenantId, userId, key)) return;
        LocalDate date = LocalDate.ofInstant(command.tappedAt(), WorkContextResolver.ZONE);
        if (attempts.countByTenantIdAndUserIdAndWorkDate(tenantId, userId, date) >= MAX_PER_DAY) return;
        TkPunchAttempt row = new TkPunchAttempt();
        row.setTenantId(tenantId);
        row.setUserId(userId);
        row.setWorkDate(date);
        row.setDirection(command.direction());
        row.setTappedAt(command.tappedAt());
        String reason = command.reason() == null || command.reason().isBlank() ? null : command.reason().strip();
        row.setReason(reason != null && reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) : reason);
        row.setIdempotencyKey(key);
        attempts.saveAndFlush(row);
    }

    private static TimekeepingException bad(String code, String messageVi) {
        return new TimekeepingException(HttpStatus.BAD_REQUEST, code, messageVi);
    }
}
