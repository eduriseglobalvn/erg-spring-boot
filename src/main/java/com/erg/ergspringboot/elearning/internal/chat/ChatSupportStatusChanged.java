package com.erg.ergspringboot.elearning.internal.chat;

/** A support ticket moved to another status; {@code requesterUserId} is who opened it. */
public record ChatSupportStatusChanged(String tenantId, String conversationId, String status, String requesterUserId,
        String actorUserId) {
}
