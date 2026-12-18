package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.AnnouncementReadResponse;
import com.erg.ergspringboot.common.response.elearning.DiscussionFeedSnapshot;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionCommentPageResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionCommentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionFeedResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionPostResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionReactionResponse;
import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.erg.ergspringboot.utils.IdGenerator;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Module-internal persistent engagement service; callers outside ELEARNING use {@code ElearningOperations}. */
@Service
public class StudentEngagementService {

    private static final Set<String> REACTIONS = Set.of("like", "love", "care", "haha", "wow", "sad", "angry");
    private static final Set<String> TARGET_TYPES = Set.of("POST", "COMMENT");

    private final LmsStudentIdentityLookup identities;
    private final JdbcTemplate jdbc;
    private final StudentDiscussionReader reader;
    private final StudentDiscussionFeedCache feeds;
    private final ApplicationEventPublisher events;

    @Autowired
    public StudentEngagementService(LmsStudentIdentityLookup identities, JdbcTemplate jdbc, ApplicationEventPublisher events,
                                    StudentDiscussionFeedCache feeds) {
        this.identities = identities;
        this.jdbc = jdbc;
        this.events = events;
        this.feeds = feeds;
        this.reader = new StudentDiscussionReader(jdbc, new NamedParameterJdbcTemplate(jdbc));
    }

    @Transactional(readOnly = true)
    public StudentDiscussionFeedResponse feed(FeedScope scope) {
        StudentIdentity student = requireStudent(scope.tenantId(), scope.actorUserId());
        int page = Math.max(0, scope.page());
        int size = Math.max(1, Math.min(50, scope.size()));
        StudentDiscussionReader.PostFilter filter = StudentDiscussionReader.PostFilter.of(scope.filter(), scope.subject());
        // The class-shared part comes from a 20 s cache; the viewer's own reactions and follows are read per call.
        DiscussionFeedSnapshot snapshot = feeds.snapshot(scope.tenantId(), student.academicClassId(), page, size, filter.kind(),
                filter.subject(), StudentDiscussionFeedCache.authorKey(filter, scope.actorUserId()), false);
        return reader.feedResponse(snapshot, scope.tenantId(), scope.actorUserId(), page, size);
    }

    /**
     * Pages the comments of a post of the student's class ({@code parentId}: the replies of one top-level comment). Same class
     * membership and visibility as the feed; a post or parent outside them is "not found".
     */
    @Transactional(readOnly = true)
    public StudentDiscussionCommentPageResponse comments(CommentsScope scope) {
        StudentIdentity student = requireStudent(scope.tenantId(), scope.actorUserId());
        requireText(scope.postId(), "postId", 36);
        String postId = scope.postId().trim();
        requirePostInClass(scope.tenantId(), postId, student.academicClassId());
        String parentId = blank(scope.parentId());
        if (parentId != null) reader.requireRootComment(scope.tenantId(), postId, parentId, false);
        int page = Math.max(0, scope.page());
        int size = Math.max(1, Math.min(50, scope.size()));
        return reader.commentPage(scope.tenantId(), scope.actorUserId(), postId, parentId, page, size, false);
    }

    @Transactional
    public StudentDiscussionPostResponse createDiscussion(CreateDiscussionCommand command) {
        StudentIdentity student = requireStudent(command.tenantId(), command.actorUserId());
        return insertThread(command, student.academicClassId());
    }

    /** A teacher or admin opens a thread in {@code classId}; the caller has checked the moderator may moderate that class. */
    @Transactional
    public StudentDiscussionPostResponse createInClass(CreateDiscussionCommand command, String classId) {
        return insertThread(command, classId);
    }

    private StudentDiscussionPostResponse insertThread(CreateDiscussionCommand command, String classId) {
        requireText(command.idempotencyKey(), "idempotencyKey", 192);
        requireText(command.title(), "title", 250);
        requireText(command.content(), "content", 4000);
        if (command.subject() != null && command.subject().trim().length() > 64) throw new BadRequestException("subject exceeds 64 characters.");
        String existing = existingId("student_discussion_threads", command.tenantId(), command.actorUserId(), command.idempotencyKey());
        if (existing != null) return reader.postById(command.tenantId(), command.actorUserId(), existing);
        String id = IdGenerator.newId();
        OffsetDateTime now = OffsetDateTime.now();
        boolean flagged = DiscussionContentFilter.flagged(command.title(), command.content());
        try {
            jdbc.update("""
                    insert into student_discussion_threads
                      (id, tenant_id, academic_class_id, title, content, assignment_id, attachment_ids,
                       author_id, idempotency_key, latest_activity_at, created_at, updated_at, subject, hidden_at)
                    values (?, ?, ?, ?, ?, ?, cast(? as jsonb), ?, ?, ?, ?, ?, ?, ?)
                    """, id, command.tenantId(), classId, command.title().trim(),
                    command.content().trim(), blank(command.assignmentId()), json(command.attachmentIds()),
                    command.actorUserId(), command.idempotencyKey().trim(), now, now, now, blank(command.subject()),
                    flagged ? now : null);
        } catch (DataIntegrityViolationException race) {
            String raced = existingId("student_discussion_threads", command.tenantId(), command.actorUserId(), command.idempotencyKey());
            if (raced != null) return reader.postById(command.tenantId(), command.actorUserId(), raced);
            throw race;
        }
        feeds.evictClass(command.tenantId(), classId);
        if (flagged) notifyAutoHidden(command.tenantId(), command.actorUserId(), id, id, "Câu hỏi");
        return reader.postById(command.tenantId(), command.actorUserId(), id);
    }

    @Transactional
    public StudentDiscussionCommentResponse reply(ReplyCommand command) {
        StudentIdentity student = requireStudent(command.tenantId(), command.actorUserId());
        requireText(command.idempotencyKey(), "idempotencyKey", 192);
        requireText(command.postId(), "postId", 36);
        requireText(command.content(), "content", 4000);
        requirePostInClass(command.tenantId(), command.postId(), student.academicClassId());
        return insertReply(command, student.academicClassId());
    }

    /**
     * A teacher or admin answers in a student thread; the caller has checked that the post belongs to {@code classId}, a class
     * the moderator may moderate. Same two-level rule, idempotency and follower notice as a student's reply.
     */
    @Transactional
    public StudentDiscussionCommentResponse replyInClass(ReplyCommand command, String classId) {
        requireText(command.idempotencyKey(), "idempotencyKey", 192);
        requireText(command.content(), "content", 4000);
        return insertReply(command, classId);
    }

    private StudentDiscussionCommentResponse insertReply(ReplyCommand command, String classId) {
        String existing = existingId("student_discussion_comments", command.tenantId(), command.actorUserId(), command.idempotencyKey());
        if (existing != null) return reader.commentById(command.tenantId(), command.actorUserId(), existing);
        String parentId = blank(command.parentCommentId());
        if (parentId != null) parentId = visibleRootComment(command.tenantId(), parentId, command.postId());
        String id = IdGenerator.newId();
        OffsetDateTime now = OffsetDateTime.now();
        boolean flagged = DiscussionContentFilter.flagged(command.content());
        try {
            jdbc.update("""
                    insert into student_discussion_comments
                      (id, tenant_id, post_id, parent_id, author_id, content, attachment_ids,
                       idempotency_key, created_at, updated_at, hidden_at)
                    values (?, ?, ?, ?, ?, ?, cast(? as jsonb), ?, ?, ?, ?)
                    """, id, command.tenantId(), command.postId(), parentId, command.actorUserId(),
                    command.content().trim(), json(command.attachmentIds()), command.idempotencyKey().trim(), now, now,
                    flagged ? now : null);
        } catch (DataIntegrityViolationException race) {
            String raced = existingId("student_discussion_comments", command.tenantId(), command.actorUserId(), command.idempotencyKey());
            if (raced != null) return reader.commentById(command.tenantId(), command.actorUserId(), raced);
            throw race;
        }
        jdbc.update("update student_discussion_threads set latest_activity_at = ?, updated_at = ? where tenant_id = ? and id = ?",
                now, now, command.tenantId(), command.postId());
        feeds.evictClass(command.tenantId(), classId);
        // An auto-hidden reply tells only its author; followers would otherwise get the hidden text as a preview.
        if (flagged) notifyAutoHidden(command.tenantId(), command.actorUserId(), command.postId(), id, "Bình luận");
        else notifyFollowers(command, id);
        return reader.commentById(command.tenantId(), command.actorUserId(), id);
    }

    /** Follow (or stop following) a thread of the student's class; followers are notified of new replies. */
    @Transactional
    public boolean follow(String tenantId, String actorUserId, String postId, boolean follow) {
        StudentIdentity student = requireStudent(tenantId, actorUserId);
        requireText(postId, "postId", 36);
        requirePostInClass(tenantId, postId, student.academicClassId());
        if (follow) {
            jdbc.update("""
                    insert into student_discussion_follows (tenant_id, post_id, user_id, created_at) values (?, ?, ?, ?)
                    on conflict (tenant_id, post_id, user_id) do nothing
                    """, tenantId, postId, actorUserId, OffsetDateTime.now());
        } else {
            jdbc.update("delete from student_discussion_follows where tenant_id = ? and post_id = ? and user_id = ?",
                    tenantId, postId, actorUserId);
        }
        return follow;
    }

    @Transactional
    public StudentDiscussionReactionResponse setReaction(SetReactionCommand command) {
        StudentIdentity student = requireStudent(command.tenantId(), command.actorUserId());
        String type = upper(command.targetType());
        String reaction = lower(command.reaction());
        if (!TARGET_TYPES.contains(type)) throw new BadRequestException("targetType must be POST or COMMENT.");
        if (!REACTIONS.contains(reaction)) throw new BadRequestException("Unsupported discussion reaction.");
        requireTargetInClass(command.tenantId(), type, command.targetId(), student.academicClassId());
        return reactInClass(command, student.academicClassId());
    }

    /** Toggles the actor's reaction on a target already checked to be in classId (student or moderator). */
    @Transactional
    public StudentDiscussionReactionResponse reactInClass(SetReactionCommand command, String classId) {
        String type = upper(command.targetType());
        String reaction = lower(command.reaction());
        if (!REACTIONS.contains(reaction)) throw new BadRequestException("Unsupported discussion reaction.");
        String current = jdbc.query("""
                select reaction from student_discussion_reactions
                where tenant_id = ? and target_type = ? and target_id = ? and user_id = ?
                """, rs -> rs.next() ? rs.getString(1) : null,
                command.tenantId(), type, command.targetId(), command.actorUserId());
        if (reaction.equals(current)) {
            jdbc.update("delete from student_discussion_reactions where tenant_id = ? and target_type = ? and target_id = ? and user_id = ?",
                    command.tenantId(), type, command.targetId(), command.actorUserId());
            current = null;
        } else {
            OffsetDateTime now = OffsetDateTime.now();
            jdbc.update("""
                    insert into student_discussion_reactions
                      (id, tenant_id, target_type, target_id, user_id, reaction, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (tenant_id, target_type, target_id, user_id)
                    do update set reaction = excluded.reaction, updated_at = excluded.updated_at
                    """, IdGenerator.newId(), command.tenantId(), type, command.targetId(), command.actorUserId(), reaction, now, now);
            current = reaction;
        }
        feeds.evictClass(command.tenantId(), classId);
        return new StudentDiscussionReactionResponse(type, command.targetId(), current,
                reader.reactionCounts(command.tenantId(), type, command.targetId()));
    }

    @Transactional
    public AnnouncementReadResponse markAnnouncementRead(MarkAnnouncementReadCommand command) {
        StudentIdentity student = requireStudent(command.tenantId(), command.actorUserId());
        Integer allowed = jdbc.queryForObject("""
                select count(*) from lms_announcements a
                where a.tenant_id = ? and a.id = ? and a.status = 'PUBLISHED'
                  and (a.target_type = 'ALL'
                    or jsonb_exists(a.academic_class_ids, ?)
                    or jsonb_exists(a.student_ids, ?))
                """, Integer.class, command.tenantId(), command.announcementId(),
                student.academicClassId(), student.studentId());
        if (allowed == null || allowed == 0) throw new ResourceNotFoundException("Announcement was not found in the student scope.");
        OffsetDateTime now = OffsetDateTime.now();
        jdbc.update("""
                insert into student_announcement_reads
                  (id, tenant_id, announcement_id, student_id, user_id, read_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (tenant_id, announcement_id, user_id)
                do update set read_at = excluded.read_at, updated_at = excluded.updated_at
                """, IdGenerator.newId(), command.tenantId(), command.announcementId(), student.studentId(),
                command.actorUserId(), now, now, now);
        return new AnnouncementReadResponse(command.announcementId(), true, now);
    }

    private void notifyFollowers(ReplyCommand command, String commentId) {
        List<String> followers = jdbc.queryForList(
                "select user_id from student_discussion_follows where tenant_id = ? and post_id = ? and user_id <> ?",
                String.class, command.tenantId(), command.postId(), command.actorUserId());
        if (followers.isEmpty()) return;
        String title = jdbc.queryForObject("select title from student_discussion_threads where tenant_id = ? and id = ?",
                String.class, command.tenantId(), command.postId());
        String content = command.content().trim();
        events.publishEvent(new ElearningNotice("discussion-reply:" + commentId, command.tenantId(), "DISCUSSION_REPLY",
                "discussion", command.postId(), "Có trả lời mới: " + title,
                content.length() > 140 ? content.substring(0, 140) : content, command.actorUserId(), followers, "elearning", null));
    }

    /** Generic reason on purpose: the notice never repeats the matched word. hidden_by stays null = hidden by the filter. */
    private void notifyAutoHidden(String tenantId, String authorId, String postId, String itemId, String what) {
        events.publishEvent(new ElearningNotice("discussion-hidden:" + itemId, tenantId, "DISCUSSION_HIDDEN", "discussion",
                postId, what + " của bạn đã bị ẩn tự động",
                "Nội dung có từ ngữ không phù hợp nên chỉ giáo viên xem được. Giáo viên sẽ xem lại và có thể hiện lại.",
                null, List.of(authorId), "elearning", null));
    }

    private StudentIdentity requireStudent(String tenantId, String actorUserId) {
        StudentIdentity student = identities.byAuthUser(tenantId, actorUserId);
        if (!student.exists() || student.academicClassId() == null || student.academicClassId().isBlank()) {
            throw new ResourceNotFoundException("Authenticated student enrollment was not found.");
        }
        return student;
    }

    private String existingId(String table, String tenantId, String actorUserId, String idempotencyKey) {
        String sql = "select id from " + table + " where tenant_id = ? and author_id = ? and idempotency_key = ?";
        return jdbc.query(sql, rs -> rs.next() ? rs.getString(1) : null, tenantId, actorUserId, idempotencyKey.trim());
    }

    private void requirePostInClass(String tenantId, String postId, String classId) {
        Integer count = jdbc.queryForObject("""
                select count(*) from student_discussion_threads
                where tenant_id = ? and id = ? and academic_class_id = ? and hidden_at is null
                """,
                Integer.class, tenantId, postId, classId);
        if (count == null || count == 0) throw new ResourceNotFoundException("Discussion post was not found in the student class.");
    }

    /** Comments have two levels: a reply to a reply attaches to the root comment of the same post. */
    private String visibleRootComment(String tenantId, String commentId, String postId) {
        String root = jdbc.query("""
                select coalesce(c.parent_id, c.id) from student_discussion_comments c
                left join student_discussion_comments parent on parent.id = c.parent_id and parent.tenant_id = c.tenant_id
                where c.tenant_id = ? and c.id = ? and c.post_id = ? and c.hidden_at is null and parent.hidden_at is null
                  and c.deleted_at is null
                """, rs -> rs.next() ? rs.getString(1) : null, tenantId, commentId, postId);
        if (root == null) throw new ResourceNotFoundException("Parent comment was not found in the discussion post.");
        return root;
    }

    private void requireTargetInClass(String tenantId, String type, String targetId, String classId) {
        if ("POST".equals(type)) {
            requirePostInClass(tenantId, targetId, classId);
            return;
        }
        Integer count = jdbc.queryForObject("""
                select count(*) from student_discussion_comments c
                join student_discussion_threads p on p.id = c.post_id and p.tenant_id = c.tenant_id
                left join student_discussion_comments parent on parent.id = c.parent_id and parent.tenant_id = c.tenant_id
                where c.tenant_id = ? and c.id = ? and p.academic_class_id = ?
                  and c.hidden_at is null and parent.hidden_at is null and p.hidden_at is null and c.deleted_at is null
                """, Integer.class, tenantId, targetId, classId);
        if (count == null || count == 0) throw new ResourceNotFoundException("Discussion comment was not found in the student class.");
    }

    private void requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) throw new BadRequestException(field + " is required.");
        if (value.trim().length() > maxLength) throw new BadRequestException(field + " exceeds " + maxLength + " characters.");
    }

    private String json(List<String> values) {
        if (values == null || values.isEmpty()) return "[]";
        return values.stream().map(value -> "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .reduce("[", (left, value) -> left.equals("[") ? left + value : left + "," + value) + "]";
    }

    private String blank(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private String upper(String value) { return value == null ? "" : value.trim().toUpperCase(); }
    private String lower(String value) { return value == null ? "" : value.trim().toLowerCase(); }

    public record FeedScope(String tenantId, String actorUserId, int page, int size, String filter, String subject) {
        public FeedScope(String tenantId, String actorUserId, int page, int size) {
            this(tenantId, actorUserId, page, size, null, null);
        }
    }
    /** {@code parentId} null: top-level comments; else the replies of that top-level comment. */
    public record CommentsScope(String tenantId, String actorUserId, String postId, String parentId, int page, int size) { }
    public record CreateDiscussionCommand(String tenantId, String actorUserId, String idempotencyKey, String title,
                                          String content, String assignmentId, List<String> attachmentIds, String subject) {
        public CreateDiscussionCommand(String tenantId, String actorUserId, String idempotencyKey, String title,
                                       String content, String assignmentId, List<String> attachmentIds) {
            this(tenantId, actorUserId, idempotencyKey, title, content, assignmentId, attachmentIds, null);
        }
    }
    public record ReplyCommand(String tenantId, String actorUserId, String idempotencyKey, String postId,
                               String parentCommentId, String content, List<String> attachmentIds) { }
    public record SetReactionCommand(String tenantId, String actorUserId, String targetType, String targetId, String reaction) { }
    public record MarkAnnouncementReadCommand(String tenantId, String actorUserId, String announcementId) { }

}
