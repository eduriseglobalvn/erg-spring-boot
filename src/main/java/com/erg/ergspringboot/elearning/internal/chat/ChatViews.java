package com.erg.ergspringboot.elearning.internal.chat;

import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** What {@link ChatService} takes and returns. */
public final class ChatViews {

    private ChatViews() {
    }

    /** The caller, already authenticated; {@code supportStaff} is IT/admin of the tenant and is resolved by the caller. */
    public record ChatActor(String tenantId, String userId, boolean supportStaff) {
    }

    public record ConversationView(String id, String kind, String title, List<ParticipantView> participants,
            MessageView lastMessage, int unreadCount, String supportStatus, String assigneeUserId, boolean readOnly,
            Instant lastMessageAt) {
    }

    public record ParticipantView(String userId, String displayName, String role, String lastReadMessageId) {
    }

    public record MessageView(String id, String conversationId, String senderId, String body, List<String> attachmentIds,
            List<AttachmentView> attachments, JsonNode link, int heartCount, boolean heartedByMe, Instant createdAt) {
    }

    public record AttachmentView(String id, String url, Integer width, Integer height) {
    }

    /** Someone a ticket may be assigned to. */
    public record SupportStaffView(String userId, String displayName) {
    }

    public record ReportView(String id, String reason, String reporterId, Instant createdAt, String resolvedBy,
            Instant resolvedAt, MessageView message, String conversationId) {
    }

    /** {@code context}: up to 10 messages before the reported one, itself and up to 10 after, oldest first. */
    public record ReportDetail(ReportView report, List<MessageView> context) {
    }
}
