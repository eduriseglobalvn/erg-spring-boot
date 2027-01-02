package com.erg.ergspringboot.elearning;

import com.erg.ergspringboot.elearning.internal.chat.ChatContact;
import com.erg.ergspringboot.elearning.internal.chat.ChatModerationService;
import com.erg.ergspringboot.elearning.internal.chat.ChatPeerLocks;
import com.erg.ergspringboot.elearning.internal.chat.ChatSanctions;
import com.erg.ergspringboot.elearning.internal.chat.ChatService;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.BannedWordsView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ChatActor;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ConversationView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.MessageView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.PeerLockView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportDetail;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.ReportView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SanctionView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportMemberView;
import com.erg.ergspringboot.elearning.internal.chat.ChatViews.SupportStaffView;
import com.erg.ergspringboot.elearning.internal.chat.ChatWordFilter;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Module entry point of Tin nhắn (direct chat and IT support tickets). */
@Service
public class ChatOperations {

    private final ChatService chat;

    private final ChatModerationService moderation;

    private final ChatPeerLocks locks;

    private final ChatSanctions sanctions;

    private final ChatWordFilter words;

    public ChatOperations(ChatService chat, ChatModerationService moderation, ChatPeerLocks locks,
            ChatSanctions sanctions, ChatWordFilter words) {
        this.chat = chat;
        this.moderation = moderation;
        this.locks = locks;
        this.sanctions = sanctions;
        this.words = words;
    }

    /** {@code admin} of the whole tenant only: the open classes of one school. */
    public List<PeerLockView> peerLocksOfSchool(ChatActor actor, String schoolId) {
        return locks.ofSchool(actor, schoolId);
    }

    public void handleReport(ChatActor actor, String reportId, String action, Integer days, String note) {
        moderation.handleReport(actor, reportId, action, days, note);
    }

    public List<SanctionView> sanctions(ChatActor actor, boolean activeOnly) {
        return sanctions.list(actor, activeOnly);
    }

    public void liftLock(ChatActor actor, String sanctionId) {
        sanctions.lift(actor, sanctionId);
    }

    public BannedWordsView bannedWords(ChatActor admin) {
        return words.list(admin);
    }

    public void addBannedWords(ChatActor admin, List<String> added) {
        words.add(admin, added);
    }

    public void removeBannedWord(ChatActor admin, String word) {
        words.remove(admin, word);
    }

    public void setBannedWordMode(ChatActor admin, String mode) {
        words.setMode(admin, mode);
    }

    /** {@code admin}: the tenant, its schools and the locked classes; otherwise the classes the actor teaches. */
    public List<PeerLockView> peerLocks(ChatActor actor, boolean admin) {
        return admin ? locks.ofAdmin(actor) : locks.ofTeacher(actor);
    }

    public void setPeerLock(ChatActor actor, boolean admin, String scope, String scopeId, boolean locked) {
        locks.set(actor, admin, scope, scopeId, locked);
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

    public void requireOwnUpload(ChatActor actor, String mediaId) {
        chat.requireOwnUpload(actor, mediaId);
    }

    public void grantDedupedUpload(ChatActor actor, String mediaId) {
        chat.grantDedupedUpload(actor, mediaId);
    }

    public void markRead(ChatActor actor, String conversationId, String messageId) {
        chat.markRead(actor, conversationId, messageId);
    }

    public MessageView setHeart(ChatActor actor, String messageId, boolean on) {
        return chat.setHeart(actor, messageId, on);
    }

    public MessageView react(ChatActor actor, String messageId, String emoji) {
        return chat.react(actor, messageId, emoji);
    }

    public ConversationView createGroup(ChatActor actor, String title, List<String> memberIds) {
        return chat.createGroup(actor, title, memberIds);
    }

    /** Null when the actor left the group. */
    public ConversationView updateGroup(ChatActor actor, String conversationId, String title, List<String> addUserIds,
            List<String> removeUserIds) {
        return chat.updateGroup(actor, conversationId, title, addUserIds, removeUserIds);
    }

    public void report(ChatActor actor, String messageId, String reason) {
        chat.report(actor, messageId, reason);
    }

    public List<ConversationView> supportQueue(ChatActor staff, String status, String assigneeUserId, String cursor) {
        return moderation.supportQueue(staff, status, assigneeUserId, cursor);
    }

    public ConversationView updateSupport(ChatActor staff, String conversationId, String status, String assigneeUserId) {
        return moderation.updateSupport(staff, conversationId, status, assigneeUserId);
    }

    public List<ReportView> reports(ChatActor actor, boolean unresolvedOnly) {
        return moderation.reports(actor, unresolvedOnly);
    }

    public ReportDetail reportDetail(ChatActor actor, String reportId) {
        return moderation.reportDetail(actor, reportId);
    }

    public void resolveReport(ChatActor actor, String reportId) {
        moderation.resolveReport(actor, reportId);
    }

    public int unreadCount(ChatActor actor) {
        return chat.unreadCount(actor);
    }

    public void setPresenceHidden(ChatActor actor, boolean hidden) {
        chat.setPresenceHidden(actor, hidden);
    }

    public boolean presenceHidden(ChatActor actor) {
        return chat.presenceHidden(actor);
    }

    public String supportContext(ChatActor staff, String conversationId) {
        return moderation.supportContext(staff, conversationId);
    }

    public List<SupportStaffView> supportStaff(ChatActor staff) {
        return moderation.supportStaff(staff);
    }

    public List<SupportMemberView> supportMembers(ChatActor admin) {
        return moderation.supportMembers(admin);
    }

    public void setSupportMember(ChatActor admin, String userId, boolean listed) {
        moderation.setSupportMember(admin, userId, listed);
    }

    public List<ChatContact> contacts(ChatActor actor) {
        return chat.contacts(actor);
    }
}
