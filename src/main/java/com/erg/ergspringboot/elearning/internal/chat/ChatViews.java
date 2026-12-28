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

    /**
     * {@code ownerUserId}: who manages a GROUP (rename, add, remove); null for the other kinds.
     * {@code peerLocked}: read-only because a teacher or admin locked chat between students.
     */
    public record ConversationView(String id, String kind, String title, List<ParticipantView> participants,
            MessageView lastMessage, int unreadCount, String supportStatus, String assigneeUserId, boolean readOnly,
            Instant lastMessageAt, String ownerUserId, boolean peerLocked) {

        public ConversationView(String id, String kind, String title, List<ParticipantView> participants,
                MessageView lastMessage, int unreadCount, String supportStatus, String assigneeUserId, boolean readOnly,
                Instant lastMessageAt) {
            this(id, kind, title, participants, lastMessage, unreadCount, supportStatus, assigneeUserId, readOnly,
                    lastMessageAt, null, false);
        }
    }

    public record ParticipantView(String userId, String displayName, String role, String lastReadMessageId,
            String classLabel, String schoolName) {
    }

    /**
     * {@code reactions}: per emoji, most used first; {@code myReaction}: the caller own one or null.
     * {@code heartCount} / {@code heartedByMe} count every reaction, for clients that only know the heart.
     */
    public record MessageView(String id, String conversationId, String senderId, String body, List<String> attachmentIds,
            List<AttachmentView> attachments, JsonNode link, int heartCount, boolean heartedByMe, Instant createdAt,
            List<ReactionView> reactions, String myReaction) {

        public MessageView(String id, String conversationId, String senderId, String body, List<String> attachmentIds,
                List<AttachmentView> attachments, JsonNode link, int heartCount, boolean heartedByMe, Instant createdAt) {
            this(id, conversationId, senderId, body, attachmentIds, attachments, link, heartCount, heartedByMe, createdAt,
                    List.of(), null);
        }
    }

    public record ReactionView(String emoji, int count) {
    }

    public record AttachmentView(String id, String url, Integer width, Integer height) {
    }

    /**
     * Whether students may message each other in a CLASS, SCHOOL or the TENANT. {@code lockedAbove}: SCHOOL or TENANT
     * when a wider lock already closes it, else null.
     */
    public record PeerLockView(String scope, String scopeId, String name, String schoolId, String schoolName,
            boolean locked, String lockedByName, Instant lockedAt, String lockedAbove) {
    }

    /** Someone a ticket may be assigned to. */
    public record SupportStaffView(String userId, String displayName) {
    }

    /** Someone whose role allows IT support; {@code listed}: shown as «IT hỗ trợ» and told of tickets. */
    public record SupportMemberView(String userId, String displayName, boolean listed) {
    }

    /** Someone in a report; class and school are a student's current ones, null for everyone else. */
    public record ReportPersonView(String userId, String displayName, String classLabel, String schoolName) {
    }

    /** {@code sender} wrote the reported message; either person is null once their account is deleted. */
    public record ReportView(String id, String reason, String reporterId, Instant createdAt, String resolvedBy,
            Instant resolvedAt, MessageView message, String conversationId, ReportPersonView sender,
            ReportPersonView reporter) {
    }

    /**
     * {@code context}: up to 10 messages before the reported one, itself and up to 10 after, oldest first.
     * {@code people}: whoever wrote one of them.
     */
    public record ReportDetail(ReportView report, List<MessageView> context, List<ReportPersonView> people) {
    }
}
