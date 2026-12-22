package com.erg.ergspringboot.elearning;

import com.erg.ergspringboot.elearning.internal.chat.ChatService;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Module entry point of Tin nhắn (direct chat and IT support tickets). */
@Service
public class ChatOperations {

    private final ChatService chat;

    public ChatOperations(ChatService chat) {
        this.chat = chat;
    }

    public ConversationView openDirect(ChatActor actor, String otherUserId) {
        return chat.openDirect(actor, otherUserId);
    }

    public ConversationView createSupport(ChatActor actor, String body, List<String> attachmentIds, JsonNode context,
                                          String idempotencyKey) {
        return chat.createSupport(actor, body, attachmentIds, context, idempotencyKey);
    }

    public List<ConversationView> list(ChatActor actor, String kind, String cursor, int limit) {
        return chat.list(actor, kind, cursor, limit);
    }

    public List<MessageView> messages(ChatActor actor, String conversationId, String beforeMessageId, int limit) {
        return chat.messages(actor, conversationId, beforeMessageId, limit);
    }

    public MessageView send(ChatActor actor, String conversationId, String body, List<String> attachmentIds, JsonNode link,
                            String idempotencyKey) {
        return chat.send(actor, conversationId, body, attachmentIds, link, idempotencyKey);
    }

    public void markRead(ChatActor actor, String conversationId, String messageId) {
        chat.markRead(actor, conversationId, messageId);
    }

    public MessageView setHeart(ChatActor actor, String messageId, boolean on) {
        return chat.setHeart(actor, messageId, on);
    }

    public void report(ChatActor actor, String messageId, String reason) {
        chat.report(actor, messageId, reason);
    }
}
