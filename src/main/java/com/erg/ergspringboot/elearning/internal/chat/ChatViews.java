package com.erg.ergspringboot.elearning.internal.chat;

import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** What {@link ChatService} takes and returns. */
public final class ChatViews {

    private ChatViews() {
    }

    /** The caller, already authenticated; {@code supportStaff} is IT/admin of the tenant and is resolved by the caller;
     *  {@code manager} runs e-learning for the tenant (Phòng đào tạo, Quản trị). */
    public record ChatActor(String tenantId, String userId, boolean supportStaff, boolean manager) {

        public ChatActor(String tenantId, String userId, boolean supportStaff) {
            this(tenantId, userId, supportStaff, false);
        }
    }

    /**
     * {@code ownerUserId}: who manages a GROUP (rename, add, remove); null for the other kinds.
     * {@code peerLocked}: read-only because a teacher or admin locked chat between students, or this student.
     * {@code memberLock}: set in the latter case.
     */
    public record ConversationView(String id, String kind, String title, List<ParticipantView> participants,
            MessageView lastMessage, int unreadCount, String supportStatus, String assigneeUserId, boolean readOnly,
            Instant lastMessageAt, String ownerUserId, boolean peerLocked, MemberLockView memberLock) {

        public ConversationView(String id, String kind, String title, List<ParticipantView> participants,
                MessageView lastMessage, int unreadCount, String supportStatus, String assigneeUserId, boolean readOnly,
                Instant lastMessageAt) {
            this(id, kind, title, participants, lastMessage, unreadCount, supportStatus, assigneeUserId, readOnly,
                    lastMessageAt, null, false, null);
        }
    }

    public record ParticipantView(String userId, String displayName, String role, String lastReadMessageId,
            String classLabel, String schoolName) {
    }

    /**
     * {@code reactions}: per emoji, most used first; {@code myReaction}: the caller own one or null.
     * {@code heartCount} / {@code heartedByMe} count every reaction, for clients that only know the heart.
     * {@code hidden}: broke the chat rules; only those who handle reports still get its content.
     */
    public record MessageView(String id, String conversationId, String senderId, String body, List<String> attachmentIds,
            List<AttachmentView> attachments, JsonNode link, int heartCount, boolean heartedByMe, Instant createdAt,
            List<ReactionView> reactions, String myReaction, boolean hidden) {

        public MessageView(String id, String conversationId, String senderId, String body, List<String> attachmentIds,
                List<AttachmentView> attachments, JsonNode link, int heartCount, boolean heartedByMe, Instant createdAt) {
            this(id, conversationId, senderId, body, attachmentIds, attachments, link, heartCount, heartedByMe, createdAt,
                    List.of(), null, false);
        }
    }

    /** The caller's own lock: {@code until} null means until someone lifts it; {@code note} was written for them. */
    public record MemberLockView(Instant until, String note) {
    }

    public record ReactionView(String emoji, int count) {
    }

    public record AttachmentView(String id, String url, Integer width, Integer height) {
    }

    /**
     * Whether students may message each other in a CLASS, SCHOOL or the TENANT. {@code lockedAbove}: SCHOOL or TENANT
     * when a wider lock already closes it, else null. The counts are of a SCHOOL's open classes.
     */
    public record PeerLockView(String scope, String scopeId, String name, String schoolId, String schoolName,
            boolean locked, String lockedByName, Instant lockedAt, String lockedAbove, Integer classCount,
            Integer lockedClassCount) {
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

    /** {@code sender} wrote the reported message; either person is null once their account is deleted.
     *  {@code offenceNo}: which time this is for a student (1 = first); null for anyone else. */
    public record ReportView(String id, String reason, String reporterId, Instant createdAt, String resolvedBy,
            Instant resolvedAt, MessageView message, String conversationId, ReportPersonView sender,
            ReportPersonView reporter, Integer offenceNo) {
    }

    /**
     * {@code context}: up to 10 messages before the reported one, itself and up to 10 after, oldest first.
     * {@code people}: whoever wrote one of them. {@code history}: what was done about the sender before, newest first.
     * {@code actions}: what the caller may do now, of DISMISS, REMIND, LOCK (1, 3 or 7 days) and LOCK_OPEN (until
     * lifted); {@code suggested} is one of them, {@code suggestedDays} goes with LOCK.
     */
    public record ReportDetail(ReportView report, List<MessageView> context, List<ReportPersonView> people,
            int reportCount, String homeroomName, List<SanctionView> history, List<String> actions, String suggested,
            Integer suggestedDays) {
    }

    /**
     * {@code kind}: DISMISS, REMIND or LOCK; a LOCK without {@code lockedUntil} lasts until lifted. {@code offenceNo}:
     * the how-manieth reminder or lock of this person it was, null for a DISMISS.
     */
    public record SanctionView(String id, ReportPersonView person, String kind, Integer days, String reason, String note,
            Integer offenceNo, Instant createdAt, String createdByName, Instant lockedUntil, boolean active,
            Instant liftedAt, String liftedByName, boolean canLift) {
    }

    /** {@code mode}: BLOCK refuses a message with one of the words, MASK sends it with them as ***. */
    public record BannedWordsView(List<String> words, String mode) {
    }
}
