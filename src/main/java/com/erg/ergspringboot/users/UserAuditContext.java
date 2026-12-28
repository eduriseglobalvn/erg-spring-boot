package com.erg.ergspringboot.users;

import com.erg.ergspringboot.common.dto.auth.AuthClientContext;

/** Framework-neutral audit metadata published by the users module boundary. */
public record UserAuditContext(String actorUserId, String requestId, String ipAddress, String userAgent) {
    public UserAuditContext {
        userAgent = AuthClientContext.fit(userAgent);
    }
}
