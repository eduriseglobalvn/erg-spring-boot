package com.erg.ergspringboot.elearning.internal.chat;

/** {@code userId} added ({@code on}) or removed a heart; {@code heartCount} is the total afterwards. */
public record ChatReactionChanged(String tenantId, String conversationId, String messageId, String userId, int heartCount,
        boolean on) {
}
