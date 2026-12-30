package com.erg.ergspringboot.platform.cache;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("erg.cache")
public class ErgCacheProperties {
    private boolean l2Enabled;
    private Set<String> l2Names = new LinkedHashSet<>();
    /**
     * Caches that also use Redis whenever L2 is on, without the server's own l2-names list naming them: per-user reads that
     * the site polls and whose writers evict them, so Redis may answer for the four times longer L2 lifetime.
     */
    private Set<String> l2ExtraNames = new LinkedHashSet<>(Set.of("notificationUnread", "chatRoomPeople", "studentTier"));
    private Duration circuitOpenDuration = Duration.ofSeconds(5);
    private int circuitFailureThreshold = 3;
    private int maxInFlightLoads = 1024;

    public boolean isL2Enabled() {
        return l2Enabled;
    }

    public void setL2Enabled(boolean l2Enabled) {
        this.l2Enabled = l2Enabled;
    }

    public Set<String> getL2Names() {
        return Set.copyOf(l2Names);
    }

    public Set<String> getL2ExtraNames() {
        return Set.copyOf(l2ExtraNames);
    }

    public void setL2ExtraNames(Set<String> l2ExtraNames) {
        this.l2ExtraNames = l2ExtraNames == null ? new LinkedHashSet<>() : new LinkedHashSet<>(l2ExtraNames);
    }

    public void setL2Names(Set<String> l2Names) {
        this.l2Names = l2Names == null ? new LinkedHashSet<>() : new LinkedHashSet<>(l2Names);
    }

    public Duration getCircuitOpenDuration() {
        return circuitOpenDuration;
    }

    public void setCircuitOpenDuration(Duration circuitOpenDuration) {
        this.circuitOpenDuration = circuitOpenDuration;
    }

    public int getCircuitFailureThreshold() {
        return circuitFailureThreshold;
    }

    public void setCircuitFailureThreshold(int circuitFailureThreshold) {
        this.circuitFailureThreshold = circuitFailureThreshold;
    }

    public int getMaxInFlightLoads() {
        return maxInFlightLoads;
    }

    public void setMaxInFlightLoads(int maxInFlightLoads) {
        if (maxInFlightLoads < 1) {
            throw new IllegalArgumentException("maxInFlightLoads must be positive");
        }
        this.maxInFlightLoads = maxInFlightLoads;
    }
}
