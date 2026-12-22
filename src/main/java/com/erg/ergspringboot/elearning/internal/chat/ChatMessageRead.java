package com.erg.ergspringboot.elearning.internal.chat;

/** A participant has read up to {@code messageId}. */
public record ChatMessageRead(String tenantId, String conversationId, String userId, String messageId) {
}
