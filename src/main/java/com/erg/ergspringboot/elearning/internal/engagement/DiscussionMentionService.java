package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.ElearningNotice;
import com.erg.ergspringboot.elearning.internal.chat.ChatAccessPolicy;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "@Tên" in a discussion post or reply: the people named get a notice that opens the post. The text itself keeps the
 * names; nothing else is stored. Only the students of the post's class and the teachers the writer may reach can be
 * named, and a hidden post or reply names nobody.
 */
@Service
public class DiscussionMentionService {

    private static final int MAX_MENTIONS = 20;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;
    private final ChatAccessPolicy people;
    private final ApplicationEventPublisher events;

    public DiscussionMentionService(JdbcTemplate jdbc, ChatAccessPolicy people, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.people = people;
        this.events = events;
    }

    /**
     * {@code itemId}: the post, or a reply in it, that {@code actorUserId} has just written. Anything else, and anyone
     * who may not be named, is ignored without an error: the post is already saved.
     */
    @Transactional
    public void notifyMentioned(String tenantId, String actorUserId, String postId, String itemId, List<String> userIds) {
        if (userIds == null || userIds.isEmpty() || postId == null || itemId == null) return;
        Set<String> wanted = userIds.stream().filter(id -> id != null && !id.isBlank() && !id.equals(actorUserId))
                .limit(MAX_MENTIONS).collect(Collectors.toCollection(LinkedHashSet::new));
        if (wanted.isEmpty()) return;
        List<Map<String, Object>> posts = jdbc.queryForList("""
                select t.academic_class_id, t.title, t.author_id, t.hidden_at from student_discussion_threads t
                where t.tenant_id = ? and t.id = ?
                """, tenantId, postId);
        if (posts.isEmpty() || posts.getFirst().get("hidden_at") != null) return;
        Map<String, Object> post = posts.getFirst();
        String text;
        if (itemId.equals(postId)) {
            if (!actorUserId.equals(post.get("author_id"))) return;
            text = jdbc.queryForObject("select content from student_discussion_threads where tenant_id = ? and id = ?",
                    String.class, tenantId, postId);
        } else {
            List<String> mine = jdbc.queryForList("""
                    select content from student_discussion_comments
                    where tenant_id = ? and id = ? and post_id = ? and author_id = ? and hidden_at is null and deleted_at is null
                    """, String.class, tenantId, itemId, postId, actorUserId);
            if (mine.isEmpty()) return;
            text = mine.getFirst();
        }
        String classId = (String) post.get("academic_class_id");
        List<String> students = namedJdbc.queryForList("""
                select auth_user_id from lms_students
                where tenant_id = :tenantId and academic_class_id = :classId and auth_user_id in (:ids)
                """, new MapSqlParameterSource("tenantId", tenantId).addValue("classId", classId).addValue("ids", wanted),
                String.class);
        List<String> teachers = people.contacts(tenantId, actorUserId).stream()
                .filter(contact -> "TEACHER".equals(contact.role()) && wanted.contains(contact.userId()))
                .map(contact -> contact.userId()).distinct().toList();
        String actor = jdbc.queryForList("select full_name from users where tenant_id = ? and id = ?", String.class,
                tenantId, actorUserId).stream().findFirst().orElse("Một người");
        String title = actor + " đã nhắc đến bạn: " + post.get("title");
        String preview = text == null ? "" : text.strip();
        if (preview.length() > 140) preview = preview.substring(0, 140);
        if (!students.isEmpty()) {
            events.publishEvent(new ElearningNotice("discussion-mention:" + itemId, tenantId, "DISCUSSION_MENTION",
                    "discussion", postId, title, preview, actorUserId, students, "elearning",
                    "/student?tab=discussion&post=" + postId));
        }
        if (!teachers.isEmpty()) {
            events.publishEvent(new ElearningNotice("discussion-mention-teacher:" + itemId, tenantId, "DISCUSSION_MENTION",
                    "discussion", postId, title, preview, actorUserId, teachers, "lms",
                    "/teacher/discussion?classId=" + classId + "&post=" + postId));
        }
    }
}
