package com.erg.ergspringboot.common.dto.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.users.UserAuditContext;
import org.junit.jupiter.api.Test;

class AuthClientContextTest {

    @Test
    void longInAppBrowserAgentFitsTheColumnsThatStoreIt() {
        String agent = "Mozilla/5.0 (iPad; CPU OS 17_5 like Mac OS X) " + "FBAN/FBIOS;".repeat(30);

        AuthClientContext context = new AuthClientContext("10.0.0.1", agent, "device-1", "iPad - " + agent, "fp-1");

        assertThat(context.userAgent()).hasSize(255).isEqualTo(agent.substring(0, 255));
        assertThat(context.deviceName()).hasSize(255).startsWith("iPad - Mozilla");
        assertThat(context.deviceId()).isEqualTo("device-1");
        assertThat(new UserAuditContext("u1", "r1", "10.0.0.1", agent).userAgent()).hasSize(255);
    }

    @Test
    void shortAndMissingValuesAreKept() {
        AuthClientContext context = new AuthClientContext(null, "Safari", null, null, null);

        assertThat(context.userAgent()).isEqualTo("Safari");
        assertThat(context.deviceName()).isNull();
    }
}
