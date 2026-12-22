package com.erg.ergspringboot.elearning.internal.chat;

/** A user switched "hide my presence" on or off. */
public record ChatPresenceHiddenChanged(String tenantId, String userId, boolean hidden) {
}
