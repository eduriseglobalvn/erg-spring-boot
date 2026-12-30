package com.erg.ergspringboot.platform.concurrency;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** How many heavy reads (class data, progress, reports, exports) run at once; the rest of the pool stays for exams and logins. */
@Component
@Validated
@ConfigurationProperties("erg.performance.heavy-read")
public class HeavyReadProperties {

    private boolean enabled = true;

    @Min(1)
    private int total = 12;

    @Min(1)
    private int perAccount = 4;

    /** Longest wait for a turn before the caller is told to come back. */
    @NotNull
    private Duration maxWait = Duration.ofSeconds(3);

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public int getPerAccount() {
        return perAccount;
    }

    public void setPerAccount(int perAccount) {
        this.perAccount = perAccount;
    }

    public Duration getMaxWait() {
        return maxWait;
    }

    public void setMaxWait(Duration maxWait) {
        this.maxWait = maxWait;
    }
}
