package com.erg.ergspringboot.auth.internal.login;

import com.erg.ergspringboot.audit.AuditOperations;
import com.erg.ergspringboot.audit.AuditOutcome;
import com.erg.ergspringboot.audit.AuditRecord;
import com.erg.ergspringboot.common.dto.auth.AuthClientContext;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttempt;
import com.erg.ergspringboot.users.persistence.auth.LoginAttemptSignal;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.SecurityEvent;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.auth.AuthLoginAttemptRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.auth.SecurityEventRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.utils.IdGenerator;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Commits authentication failure controls independently from the login transaction. */
@Service
public class LoginFailureEnforcementService {

    private static final Logger log = LoggerFactory.getLogger(LoginFailureEnforcementService.class);
    private static final String DEFAULT_TENANT = "erg";
    private static final List<String> FAILED_RESULTS = List.of("FAILED", "FAILURE");
    static final String INVALID_CREDENTIALS = "invalid_credentials";
    static final String TEMPORARILY_LOCKED = "account_temporarily_locked";

    private final int maxFailedLogin;
    private final Duration failedLoginWindow;
    private final Duration blockDuration;

    private final UserRepository userRepository;
    private final AuthSessionRepository sessionRepository;
    private final AuthLoginAttemptRepository attemptRepository;
    private SecurityEventRepository securityEventRepository;
    private AuditOperations audit;
    private MeterRegistry meters;

    @Autowired
    public LoginFailureEnforcementService(
            UserRepository userRepository,
            AuthSessionRepository sessionRepository,
            AuthLoginAttemptRepository attemptRepository,
            ErgAuthProperties properties
    ) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.attemptRepository = attemptRepository;
        this.maxFailedLogin = Math.max(1, properties.getMaxFailedLogin());
        this.failedLoginWindow = properties.getFailedLoginWindow();
        this.blockDuration = properties.getBlockDuration();
    }

    /** Compatibility constructor using the documented defaults (20 failures / 5m window / 5m block). */
    public LoginFailureEnforcementService(
            UserRepository userRepository,
            AuthSessionRepository sessionRepository,
            AuthLoginAttemptRepository attemptRepository
    ) {
        this(userRepository, sessionRepository, attemptRepository, new ErgAuthProperties());
    }

    /**
     * When the account's lockout ends, empty when it is not locked. The lockout is derived from durable
     * attempt history: {@code maxFailedLogin} consecutive wrong passwords (no success in between) within
     * {@code failedLoginWindow} lock the account until {@code blockDuration} after the latest one. Attempts
     * refused while locked are not counted, so a lock is not extended indefinitely by the attacker.
     */
    @Transactional(readOnly = true)
    public Optional<OffsetDateTime> temporarilyLockedUntil(User user) {
        if (user == null || user.getId() == null) {
            return Optional.empty();
        }
        List<LoginAttemptSignal> signals = attemptRepository.findSignalsByUserId(
                user.getId(), PageRequest.of(0, AuthLoginAttemptRepository.LOCKOUT_SCAN_LIMIT));
        return AuthLoginAttemptRepository.lockedUntil(signals, maxFailedLogin, failedLoginWindow, blockDuration,
                OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Autowired(required = false)
    void setSecurityEventRepository(SecurityEventRepository securityEventRepository) {
        this.securityEventRepository = securityEventRepository;
    }

    @Autowired(required = false)
    void setAuditOperations(AuditOperations audit) {
        this.audit = audit;
    }

    @Autowired(required = false)
    void setMeterRegistry(MeterRegistry meters) {
        this.meters = meters;
    }

    /**
     * X-003: every login, success or failure, lands in the audit log the admin reads. Email and password
     * are never written; the attempt row keeps the email for lockout counting.
     */
    void auditLogin(String userId, String tenantId, AuthClientContext context, String portal,
                    boolean success, String reason) {
        if (audit == null) {
            return;
        }
        String tenant = tenantId == null || tenantId.isBlank() ? DEFAULT_TENANT : tenantId.trim();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("portal", portal);
        if (reason != null) details.put("reason", reason);
        if (context != null) {
            details.put("ip", context.ipAddress());
            details.put("userAgent", context.userAgent());
            details.put("deviceName", context.deviceName());
        }
        AuditRecord record = new AuditRecord(tenant, userId, "TENANT", tenant,
                success ? "auth.login.success" : "auth.login.failed", "USER", userId,
                success ? AuditOutcome.SUCCESS : AuditOutcome.FAILURE, null, null, null, details,
                null, OffsetDateTime.now(ZoneOffset.UTC), null);
        AuditOperations target = audit;
        // The outbox write opens its own transaction: inside the login's it would take a second connection.
        DeferredLoginAudit.write(() -> target.capture(record));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordInvalidCredentials(
            User user, String attemptedEmail, AuthClientContext context, String portal
    ) {
        recordFailure(user, attemptedEmail, context, portal, INVALID_CREDENTIALS, true);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(
            User user,
            String attemptedEmail,
            AuthClientContext context,
            String portal,
            String reason,
            boolean enforceThreshold
    ) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String email = attemptedEmail == null ? null : attemptedEmail.trim().toLowerCase();
        String tenantId = user == null || user.getTenantId() == null || user.getTenantId().isBlank()
                ? DEFAULT_TENANT
                : user.getTenantId().trim();

        AuthLoginAttempt attempt = new AuthLoginAttempt();
        attempt.setId(IdGenerator.newId());
        attempt.setTenantId(tenantId);
        attempt.setUserId(user == null ? null : user.getId());
        attempt.setAttemptedEmail(email);
        attempt.setIpAddress(context == null ? null : context.ipAddress());
        attempt.setUserAgent(context == null ? null : context.userAgent());
        attempt.setDeviceId(context == null || context.deviceId() == null ? "web" : context.deviceId());
        attempt.setDeviceName(context == null || context.deviceName() == null ? "Browser" : context.deviceName());
        attempt.setPortal(portal);
        attempt.setResult("FAILED");
        attempt.setReason(reason);
        attempt.setCreatedAt(now);
        attemptRepository.save(attempt);
        auditLogin(attempt.getUserId(), tenantId, context, portal, false, reason);
        // Account id and a fixed reason only: no email, password or token. An unknown account has no id.
        log.warn("AUTH_LOGIN_FAILED user={} portal={} reason={}", attempt.getUserId(), portal, reason);
        if (meters != null) meters.counter("erg.auth.login.failed", "reason", reason == null ? "none" : reason).increment();

        if (!enforceThreshold || user == null) {
            return;
        }
        OffsetDateTime since = now.minus(failedLoginWindow);
        long emailFailures = email == null ? 0 : attemptRepository
                .countByAttemptedEmailIgnoreCaseAndResultInAndCreatedAtAfter(email, FAILED_RESULTS, since);
        long ipFailures = context == null || context.ipAddress() == null ? 0 : attemptRepository
                .countByIpAddressAndResultInAndCreatedAtAfter(context.ipAddress(), FAILED_RESULTS, since);
        if (emailFailures < maxFailedLogin && ipFailures < maxFailedLogin) {
            return;
        }

        if (securityEventRepository != null) {
            SecurityEvent event = new SecurityEvent();
            event.setId(IdGenerator.newId());
            event.setTenantId(tenantId);
            event.setUserId(user.getId());
            event.setEventType("LOGIN_THROTTLE_REQUIRED");
            event.setSeverity("HIGH");
            event.setPortal(portal);
            event.setDeviceId(context == null ? null : context.deviceId());
            event.setIpAddress(context == null ? null : context.ipAddress());
            event.setReason("failed_login_threshold_reached");
            event.setResult("CHALLENGE_REQUIRED");
            event.setRiskCode("CREDENTIAL_ABUSE_THRESHOLD");
            event.setOccurredAt(now);
            securityEventRepository.save(event);
        }
    }
}
