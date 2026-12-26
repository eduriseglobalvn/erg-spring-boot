package com.erg.ergspringboot.exception.auth;

import com.erg.ergspringboot.exception.ApiException;
import java.util.OptionalLong;
import org.springframework.http.HttpStatus;

public abstract class AuthFailure extends ApiException {

    protected AuthFailure(HttpStatus status, String code, String message) {
        super(status, code, "Authentication Error", message);
    }

    public static final class InvalidCredentials extends AuthFailure {
        public InvalidCredentials() {
            super(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS", "invalid email or password");
        }
    }

    public static final class EmailExists extends AuthFailure {
        public EmailExists() {
            super(HttpStatus.CONFLICT, "EMAIL_EXISTS", "email already registered");
        }
    }

    public static final class EmailNotVerified extends AuthFailure {
        public EmailNotVerified() {
            super(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED", "email not verified");
        }
    }

    public static final class TooManyAttempts extends AuthFailure {
        public TooManyAttempts() {
            super(HttpStatus.TOO_MANY_REQUESTS, "AUTH_TOO_MANY_ATTEMPTS", "too many login attempts, please try again later");
        }

        @Override
        public OptionalLong retryAfterSeconds() { return OptionalLong.of(60); }
    }

    /** Every password-hash slot stayed busy past the wait limit; the client should retry shortly. */
    public static final class PasswordHashBusy extends AuthFailure {
        public PasswordHashBusy() {
            super(HttpStatus.TOO_MANY_REQUESTS, "AUTH_PASSWORD_HASH_BUSY", "server is busy, please try again in a moment");
        }

        @Override
        public OptionalLong retryAfterSeconds() { return OptionalLong.of(2); }
    }

    public static final class IpBlocked extends AuthFailure {
        public IpBlocked() {
            super(HttpStatus.FORBIDDEN, "AUTH_IP_BLOCKED", "login from this IP is blocked");
        }
    }

    public static final class GeoBlocked extends AuthFailure {
        public GeoBlocked() {
            super(HttpStatus.FORBIDDEN, "AUTH_GEO_BLOCKED", "login from this region is not allowed");
        }
    }

    /** Blocked by an administrator; only an administrator can lift it. */
    public static final class AccountLocked extends AuthFailure {
        public AccountLocked() {
            super(HttpStatus.FORBIDDEN, "ACCOUNT_LOCKED", "account blocked by an administrator");
        }
    }

    /** Too many wrong passwords in a row; ends by itself after {@link #retryAfterSeconds()} or when someone unlocks it. */
    public static final class AccountTemporarilyLocked extends AuthFailure {
        private final long retryAfterSeconds;

        public AccountTemporarilyLocked(long retryAfterSeconds) {
            super(HttpStatus.LOCKED, "ACCOUNT_TEMPORARILY_LOCKED", "account temporarily locked after too many wrong passwords");
            this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
        }

        @Override
        public OptionalLong retryAfterSeconds() { return OptionalLong.of(retryAfterSeconds); }
    }

    public static final class AccountDisabled extends AuthFailure {
        public AccountDisabled() {
            super(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "account is inactive");
        }
    }

    public static final class LoginInProgress extends AuthFailure {
        public LoginInProgress() {
            super(HttpStatus.CONFLICT, "AUTH_LOGIN_IN_PROGRESS", "another login for this account is still being processed");
        }
    }

    public static final class DeviceLimitExceeded extends AuthFailure {
        private final String tenantId;
        private final String userId;
        private final String deviceId;
        private final String deviceName;

        /** Carries the refused device so the login can record it for the class teacher to approve. */
        public DeviceLimitExceeded(int limit, String tenantId, String userId, String deviceId, String deviceName) {
            super(HttpStatus.CONFLICT, "DEVICE_LIMIT_EXCEEDED", "Tài khoản đang đăng nhập trên " + limit
                    + " thiết bị. Hãy đăng xuất ở một thiết bị cũ, hoặc nhờ giáo viên chủ nhiệm duyệt thiết bị này.");
            this.tenantId = tenantId;
            this.userId = userId;
            this.deviceId = deviceId;
            this.deviceName = deviceName;
        }

        public String tenantId() { return tenantId; }
        public String userId() { return userId; }
        public String deviceId() { return deviceId; }
        public String deviceName() { return deviceName; }
    }

    public static final class PortalForbidden extends AuthFailure {
        public PortalForbidden() {
            super(HttpStatus.FORBIDDEN, "PORTAL_FORBIDDEN", "account is not entitled to this portal");
        }
    }

    public static final class AccountActivationRequired extends AuthFailure {
        public AccountActivationRequired() {
            super(HttpStatus.FORBIDDEN, "ACCOUNT_ACTIVATION_REQUIRED", "account activation and required identity actions are incomplete");
        }
    }

    public static final class InvalidToken extends AuthFailure {
        public InvalidToken() {
            super(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "invalid or expired refresh token");
        }
    }

}
