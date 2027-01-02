package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.DiscussionFeedSnapshot;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionCommentPageResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionFeedResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionModerationClassResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionModerationResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentDiscussionPostResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Teacher/admin moderation of student discussions. A tenant-wide admin opens every class of the tenant;
 * anyone else only the classes they teach (homeroom or assigned homework, as the LMS teacher class list).
 */
@Service
public class StudentDiscussionModerationService {

    private final ClassroomRepository classrooms;
    private final JdbcTemplate jdbc;
    private final StudentDiscussionReader reader;
    private final StudentDiscussionFeedCache feeds;

    public StudentDiscussionModerationService(ClassroomRepository classrooms, JdbcTemplate jdbc, StudentDiscussionFeedCache feeds) {
        this.classrooms = classrooms;
        this.feeds = feeds;
        this.jdbc = jdbc;
        this.reader = new StudentDiscussionReader(jdbc, new NamedParameterJdbcTemplate(jdbc));
    }

    @Transactional(readOnly = true)
    public List<StudentDiscussionModerationClassResponse> classes(Moderator moderator) {
        Map<String, int[]> counts = counts(moderator.tenantId());
        if (moderator.tenantWide()) {
            return jdbc.query("select c.id, c.name, "
                    + "(select u.name from education_units u where u.id = c.school_id and u.tenant_id = c.tenant_id) as school_name "
                            + "from academic_classes c where c.tenant_id = ? order by c.name, c.id",
                    (rs, row) -> new StudentDiscussionModerationClassResponse(rs.getString("id"), rs.getString("name"), rs.getString("school_name"),
                            count(counts, rs.getString("id"), 0), count(counts, rs.getString("id"), 1)),
                    moderator.tenantId());
        }
        return classrooms.findTeacherClassOptions(moderator.tenantId(), moderator.userId()).stream()
                .map(option -> new StudentDiscussionModerationClassResponse(option.id(), option.name(), null,
                        count(counts, option.id(), 0), count(counts, option.id(), 1))).toList();
    }

    /** Class id -> its posts, and its hidden posts and comments. */
    private Map<String, int[]> counts(String tenantId) {
        Map<String, int[]> counts = new HashMap<>();
        jdbc.query("""
                select t.academic_class_id, count(*) as posts, count(t.hidden_at) + coalesce(sum(c.hidden), 0) as hidden
                from student_discussion_threads t
                left join (select post_id, count(*) as hidden from student_discussion_comments
                           where tenant_id = ? and hidden_at is not null group by post_id) c on c.post_id = t.id
                where t.tenant_id = ? group by t.academic_class_id
                """, rs -> {
            counts.put(rs.getString(1), new int[] {rs.getInt(2), rs.getInt(3)});
        }, tenantId, tenantId);
        return counts;
    }

    private static int count(Map<String, int[]> counts, String classId, int which) {
        int[] found = counts.get(classId);
        return found == null ? 0 : found[which];
    }

    @Transactional(readOnly = true)
    public StudentDiscussionFeedResponse feed(Moderator moderator, String classId, int page, int size) {
        String safeClassId = requireClass(moderator, classId);
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(50, size));
        // Includes hidden items (flagged); the class-shared page is cached 20 s and evicted by every writer below.
        DiscussionFeedSnapshot snapshot = feeds.snapshot(moderator.tenantId(), safeClassId, safePage, safeSize, "ALL", null, "-", true);
        return reader.feedResponse(snapshot, moderator.tenantId(), moderator.userId(), safePage, safeSize);
    }

    /**
     * Pages the comments of a post (or the replies of one top-level comment) including hidden ones. The post's class must be
     * in the moderator's scope, as for the feed; a post outside it is reported as not found so its existence is not leaked.
     */
    @Transactional(readOnly = true)
    public StudentDiscussionCommentPageResponse comments(Moderator moderator, String postId, String parentId, int page, int size) {
        String post = postId == null ? "" : postId.trim();
        if (post.isEmpty() || post.length() > 36) throw new BadRequestException("postId is required.");
        String classId = jdbc.query("select academic_class_id from student_discussion_threads where tenant_id = ? and id = ?",
                rs -> rs.next() ? rs.getString(1) : null, moderator.tenantId(), post);
        try {
            if (classId == null) throw new ResourceNotFoundException("Discussion post was not found.");
            requireClass(moderator, classId);
        } catch (ForbiddenException outOfScope) {
            throw new ResourceNotFoundException("Discussion post was not found.");
        }
        String parent = parentId == null || parentId.isBlank() ? null : parentId.trim();
        if (parent != null) reader.requireRootComment(moderator.tenantId(), post, parent, true);
        return reader.commentPage(moderator.tenantId(), moderator.userId(), post, parent, Math.max(0, page),
                Math.max(1, Math.min(50, size)), true);
    }

    /** The class of a post or comment the moderator may moderate. */
    @Transactional(readOnly = true)
    public String requireTargetClass(Moderator moderator, String targetType, String targetId) {
        return requireTarget(moderator, targetType, targetId).classId();
    }

    /** The class of a post the moderator may moderate (a teacher reply goes there); outside the scope it is forbidden. */
    @Transactional(readOnly = true)
    public String requirePostClass(Moderator moderator, String postId) {
        return requireTarget(moderator, "POST", postId).classId();
    }

    /** The teacher pins a thread to the top of the class list; unpinning clears it. */
    @Transactional
    public StudentDiscussionPostResponse setPinned(Moderator moderator, String postId, boolean pinned) {
        Target target = requireTarget(moderator, "POST", postId);
        OffsetDateTime now = OffsetDateTime.now();
        jdbc.update("update student_discussion_threads set pinned_at = ?, pinned_by = ?, updated_at = ? where tenant_id = ? and id = ?",
                pinned ? now : null, pinned ? moderator.userId() : null, now, moderator.tenantId(), target.id());
        feeds.evictClass(moderator.tenantId(), target.classId());
        return reader.postById(moderator.tenantId(), moderator.userId(), target.id());
    }

    /** The teacher marks a visible reply of the thread as the chosen answer; a null {@code commentId} clears the choice. */
    @Transactional
    public StudentDiscussionPostResponse acceptReply(Moderator moderator, String postId, String commentId) {
        Target target = requireTarget(moderator, "POST", postId);
        String accepted = commentId == null || commentId.isBlank() ? null : commentId.trim();
        if (accepted != null) {
            Integer count = jdbc.queryForObject("""
                    select count(*) from student_discussion_comments c
                    left join student_discussion_comments parent on parent.id = c.parent_id and parent.tenant_id = c.tenant_id
                    where c.tenant_id = ? and c.id = ? and c.post_id = ? and c.hidden_at is null and parent.hidden_at is null
                      and c.deleted_at is null
                    """, Integer.class, moderator.tenantId(), accepted, target.id());
            if (count == null || count == 0) throw new ResourceNotFoundException("Reply was not found in the discussion thread.");
        }
        jdbc.update("update student_discussion_threads set accepted_comment_id = ?, updated_at = ? where tenant_id = ? and id = ?",
                accepted, OffsetDateTime.now(), moderator.tenantId(), target.id());
        feeds.evictClass(moderator.tenantId(), target.classId());
        return reader.postById(moderator.tenantId(), moderator.userId(), target.id());
    }

    @Transactional
    public StudentDiscussionModerationResponse setHidden(Moderator moderator, String targetType, String targetId, boolean hidden) {
        Target target = requireTarget(moderator, targetType, targetId);
        OffsetDateTime now = OffsetDateTime.now();
        if (hidden && "COMMENT".equals(target.type())) clearAcceptedUnder(moderator.tenantId(), target.id());
        jdbc.update("update " + target.table() + " set hidden_at = ?, hidden_by = ?, updated_at = ? where tenant_id = ? and id = ?",
                hidden ? now : null, hidden ? moderator.userId() : null, now, moderator.tenantId(), target.id());
        feeds.evictClass(moderator.tenantId(), target.classId()); // a hidden post or comment must vanish from student feeds at once
        return new StudentDiscussionModerationResponse(target.type(), target.id(), hidden, false);
    }

    /**
     * A post, and the moderator's own comment, are removed with everything under them. Someone else's comment is soft deleted:
     * the row and its replies stay, and everyone sees "Giáo viên đã xoá bình luận do vi phạm" in its place.
     */
    @Transactional
    public StudentDiscussionModerationResponse delete(Moderator moderator, String targetType, String targetId) {
        Target target = requireTarget(moderator, targetType, targetId);
        if ("COMMENT".equals(target.type()) && !moderator.userId().equals(jdbc.queryForObject(
                "select author_id from student_discussion_comments where tenant_id = ? and id = ?",
                String.class, moderator.tenantId(), target.id()))) {
            OffsetDateTime now = OffsetDateTime.now();
            jdbc.update("delete from student_discussion_reactions where tenant_id = ? and target_type = 'COMMENT' and target_id = ?",
                    moderator.tenantId(), target.id());
            jdbc.update("update student_discussion_threads set accepted_comment_id = null where tenant_id = ? and accepted_comment_id = ?",
                    moderator.tenantId(), target.id());
            jdbc.update("""
                    update student_discussion_comments set deleted_at = coalesce(deleted_at, ?), deleted_by = coalesce(deleted_by, ?),
                      updated_at = ? where tenant_id = ? and id = ?
                    """, now, moderator.userId(), now, moderator.tenantId(), target.id());
            feeds.evictClass(moderator.tenantId(), target.classId());
            return new StudentDiscussionModerationResponse(target.type(), target.id(), false, true);
        }
        // Reactions have no foreign key: drop those of the target and of every comment the cascade removes.
        if ("POST".equals(target.type())) {
            jdbc.update("""
                    delete from student_discussion_reactions
                    where tenant_id = ? and ((target_type = 'POST' and target_id = ?)
                      or (target_type = 'COMMENT' and target_id in (
                          select id from student_discussion_comments where tenant_id = ? and post_id = ?)))
                    """, moderator.tenantId(), target.id(), moderator.tenantId(), target.id());
        } else {
            jdbc.update("""
                    delete from student_discussion_reactions
                    where tenant_id = ? and target_type = 'COMMENT' and target_id in (
                        select id from student_discussion_comments where tenant_id = ? and (id = ? or parent_id = ?))
                    """, moderator.tenantId(), moderator.tenantId(), target.id(), target.id());
        }
        if ("COMMENT".equals(target.type())) clearAcceptedUnder(moderator.tenantId(), target.id());
        jdbc.update("delete from " + target.table() + " where tenant_id = ? and id = ?", moderator.tenantId(), target.id());
        feeds.evictClass(moderator.tenantId(), target.classId());
        return new StudentDiscussionModerationResponse(target.type(), target.id(), false, true);
    }

    /** A hidden or deleted comment (or one under it) stops being the chosen answer. */
    private void clearAcceptedUnder(String tenantId, String commentId) {
        jdbc.update("""
                update student_discussion_threads set accepted_comment_id = null
                where tenant_id = ? and accepted_comment_id in (
                    select id from student_discussion_comments where tenant_id = ? and (id = ? or parent_id = ?))
                """, tenantId, tenantId, commentId, commentId);
    }

    private Target requireTarget(Moderator moderator, String targetType, String targetId) {
        String type = targetType == null ? "" : targetType.trim().toUpperCase();
        String id = targetId == null ? "" : targetId.trim();
        if (!type.equals("POST") && !type.equals("COMMENT")) throw new BadRequestException("targetType must be POST or COMMENT.");
        if (id.isEmpty()) throw new BadRequestException("targetId is required.");
        String classId = jdbc.query(type.equals("POST")
                        ? "select academic_class_id from student_discussion_threads where tenant_id = ? and id = ?"
                        : """
                          select p.academic_class_id from student_discussion_comments c
                          join student_discussion_threads p on p.id = c.post_id and p.tenant_id = c.tenant_id
                          where c.tenant_id = ? and c.id = ?
                          """,
                rs -> rs.next() ? rs.getString(1) : null, moderator.tenantId(), id);
        if (classId == null) throw new ResourceNotFoundException("Discussion item was not found.");
        requireClass(moderator, classId);
        return new Target(type, id, type.equals("POST") ? "student_discussion_threads" : "student_discussion_comments", classId);
    }

    /** The class id when the moderator may moderate it; otherwise not found. */
    public String requireClass(Moderator moderator, String classId) {
        if (classId == null || classId.isBlank()) throw new BadRequestException("classId is required.");
        String id = classId.trim();
        boolean allowed;
        if (moderator.tenantWide()) {
            Integer count = jdbc.queryForObject("select count(*) from academic_classes where tenant_id = ? and id = ?",
                    Integer.class, moderator.tenantId(), id);
            allowed = count != null && count > 0;
        } else {
            allowed = classrooms.findTeacherClassOptions(moderator.tenantId(), moderator.userId()).stream()
                    .anyMatch(option -> id.equals(option.id()));
        }
        if (!allowed) throw new ForbiddenException("The class is outside the discussion moderator scope.");
        return id;
    }

    public record Moderator(String tenantId, String userId, boolean tenantWide) { }

    private record Target(String type, String id, String table, String classId) { }
}
