package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReactionView;
import java.util.List;

/**
 * {@code userId} set ({@code on}) or removed their reaction; {@code heartCount} is the total afterwards,
 * {@code reactions} the counts per emoji and {@code emoji} what the user has now (null when removed).
 */
public record ChatReactionChanged(String tenantId, String conversationId, String messageId, String userId, int heartCount,
        boolean on, List<ReactionView> reactions, String emoji) {
}
