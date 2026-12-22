package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import java.util.List;

/** A new message; {@code recipientUserIds} are the participants other than the sender. */
public record ChatMessageSent(String tenantId, String conversationId, MessageView message, List<String> recipientUserIds) {
}
