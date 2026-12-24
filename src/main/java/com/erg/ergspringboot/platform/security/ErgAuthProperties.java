package com.erg.ergspringboot.platform.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** Authentication transport settings shared by the BFF adapters. */
@Component
@Validated
@ConfigurationProperties("erg.auth")
public class ErgAuthProperties {

    private boolean bffEnabled;
    private String bffTenantId = "erg";

    @Valid
    private final LoginRateLimit loginRateLimit = new LoginRateLimit();

    /**
     * Wrong passwords per account inside {@link #failedLoginWindow} before the account is locked. Owner 24/12/2026 (#282): a
     * child who mistypes a few times must not be locked (5 in 15 minutes was), only someone hammering the login: 20 in
     * 5 minutes is 4 a minute kept up, which typing by hand does not reach. Keep the block at least as long as the window,
     * or failures from before the block still count once it ends.
     */
    @Min(1)
    @Max(1000)
    private int maxFailedLogin = 20;
    private java.time.Duration failedLoginWindow = java.time.Duration.ofMinutes(5);
    private java.time.Duration blockDuration = java.time.Duration.ofMinutes(5);

    /** Argon2 hashes allowed at once (each one allocates ~16 MB); callers beyond this wait, then get 429. */
    @Min(1)
    @Max(256)
    private int passwordHashConcurrency = 3;

    /** Password of a new student account, and what a teacher's reset returns it to (owner rule 21/11/2026). */
    @jakarta.validation.constraints.Size(min = 6, max = 128)
    private String studentDefaultPassword = "erg2026";

    /** Devices a student may have signed in at once; one more needs the class teacher (BUG-056). */
    @Min(1)
    @Max(50)
    private int studentDeviceLimit = 4;

    /** Devices a staff account keeps signed in; one more signs out the least recently used (BUG-057). */
    @Min(1)
    @Max(50)
    private int staffDeviceLimit = 5;

    /** A student device that has not refreshed its session for this long no longer holds a slot. */
    private java.time.Duration deviceIdleTimeout = java.time.Duration.ofHours(2);

    public int getStudentDeviceLimit() { return studentDeviceLimit; }
    public void setStudentDeviceLimit(int studentDeviceLimit) { this.studentDeviceLimit = studentDeviceLimit; }
    public int getStaffDeviceLimit() { return staffDeviceLimit; }
    public void setStaffDeviceLimit(int staffDeviceLimit) { this.staffDeviceLimit = staffDeviceLimit; }
    public java.time.Duration getDeviceIdleTimeout() { return deviceIdleTimeout; }
    public void setDeviceIdleTimeout(java.time.Duration deviceIdleTimeout) { this.deviceIdleTimeout = deviceIdleTimeout; }

    public String getStudentDefaultPassword() { return studentDefaultPassword; }
    public void setStudentDefaultPassword(String studentDefaultPassword) { this.studentDefaultPassword = studentDefaultPassword; }

    public int getPasswordHashConcurrency() { return passwordHashConcurrency; }
    public void setPasswordHashConcurrency(int passwordHashConcurrency) { this.passwordHashConcurrency = passwordHashConcurrency; }

    public int getMaxFailedLogin() { return maxFailedLogin; }
    public void setMaxFailedLogin(int maxFailedLogin) { this.maxFailedLogin = maxFailedLogin; }
    public java.time.Duration getFailedLoginWindow() { return failedLoginWindow; }
    public void setFailedLoginWindow(java.time.Duration failedLoginWindow) { this.failedLoginWindow = failedLoginWindow; }
    public java.time.Duration getBlockDuration() { return blockDuration; }
    public void setBlockDuration(java.time.Duration blockDuration) { this.blockDuration = blockDuration; }

    @AssertTrue(message = "erg.auth.failed-login-window and erg.auth.block-duration must be positive")
    public boolean isLockoutDurationValid() {
        return failedLoginWindow != null && !failedLoginWindow.isNegative() && !failedLoginWindow.isZero()
                && blockDuration != null && !blockDuration.isNegative() && !blockDuration.isZero();
    }

    public boolean isBffEnabled() {
        return bffEnabled;
    }

    public void setBffEnabled(boolean bffEnabled) {
        this.bffEnabled = bffEnabled;
    }

    public String getBffTenantId() {
        return bffTenantId;
    }

    public void setBffTenantId(String bffTenantId) {
        this.bffTenantId = bffTenantId == null ? "" : bffTenantId.trim();
    }

    public LoginRateLimit getLoginRateLimit() {
        return loginRateLimit;
    }

    @AssertTrue(message = "erg.auth.bff-tenant-id must not be blank")
    public boolean isBffTenantIdValid() {
        return bffTenantId != null && !bffTenantId.isBlank();
    }

    public static final class LoginRateLimit {
        private boolean enabled = true;
        @Min(1)
        @Max(100_000)
        private int sourcePerMinute = 30;
        @Min(1)
        @Max(100_000)
        private int accountPerMinute = 10;
        @Min(1)
        @Max(100_000)
        private int devicePerMinute = 20;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getSourcePerMinute() { return sourcePerMinute; }
        public void setSourcePerMinute(int sourcePerMinute) { this.sourcePerMinute = sourcePerMinute; }
        public int getAccountPerMinute() { return accountPerMinute; }
        public void setAccountPerMinute(int accountPerMinute) { this.accountPerMinute = accountPerMinute; }
        public int getDevicePerMinute() { return devicePerMinute; }
        public void setDevicePerMinute(int devicePerMinute) { this.devicePerMinute = devicePerMinute; }
    }
}
