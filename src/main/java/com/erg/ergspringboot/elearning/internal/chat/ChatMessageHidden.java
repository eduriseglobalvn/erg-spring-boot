package com.erg.ergspringboot.elearning.internal.chat;

/** A reported message was hidden from everyone in its conversation. */
public record ChatMessageHidden(String tenantId, String conversationId, String messageId) {
}
