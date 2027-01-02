package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.SelfPracticeTopicResponse;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.SelfPracticeParts;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * BUG-050: the admin switch "Hiện trong Tự ôn" of each curriculum topic (curriculum_topics.self_practice_hidden, default
 * shown). The learner catalog, the part ids and the attempt start all read it through the Tự ôn quiz SQL of the LMS.
 */
@Service
public class SelfPracticeTopicSettings {

    private final NamedParameterJdbcTemplate jdbc;
    private final LmsAssignmentAccessPolicy assignments;

    public SelfPracticeTopicSettings(JdbcTemplate jdbc, LmsAssignmentAccessPolicy assignments) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.assignments = assignments;
    }

    /** Every non-archived topic of the tenant, by subject, Module and topic, with its bank questions and Tự ôn parts. */
    @Transactional(readOnly = true)
    public List<SelfPracticeTopicResponse> topics(String tenantId) {
        Map<String, int[]> counts = new HashMap<>(); // topicId -> {questions, parts}
        List<String> bank = assignments.selfPracticeBankQuizIds(tenantId);
        if (!bank.isEmpty()) {
            jdbc.query("""
                    select q.category_id, count(vq.id) as questions, %s as roomy
                    from lms_quizzes q
                    join quiz_versions v on v.tenant_id = q.tenant_id and v.quiz_id = q.id and v.is_active
                    left join quiz_version_questions vq on vq.quiz_version_id = v.id
                    left join curriculum_topics t on t.tenant_id = q.tenant_id and t.id = q.category_id
                    where q.tenant_id = :t and q.id in (:ids)
                    group by q.id, q.category_id, q.created_at, t.id, t.created_at
                    """.formatted(SelfPracticeParts.ROOMY_SQL), new MapSqlParameterSource("t", tenantId).addValue("ids", bank), rs -> {
                int questions = rs.getInt("questions");
                int[] topic = counts.computeIfAbsent(rs.getString("category_id"), k -> new int[2]);
                topic[0] += questions;
                topic[1] += SelfPracticeParts.count(questions, rs.getBoolean("roomy")); // parts are cut per quiz, never across quizzes
            });
        }
        return jdbc.query("""
                select s.id as subject_id, s.name as subject_name, l.id as level_id, l.name as level_name,
                       t.id as topic_id, t.name as topic_name, t.self_practice_hidden
                from curriculum_topics t
                join curriculum_levels l on l.tenant_id = t.tenant_id and l.id = t.level_id
                join curriculum_subjects s on s.tenant_id = l.tenant_id and s.id = l.subject_id
                where t.tenant_id = :t
                  and coalesce(lower(s.status), '') <> 'archived' and coalesce(lower(l.status), '') <> 'archived'
                  and coalesce(lower(t.status), '') <> 'archived'
                order by s.name, l.sort_order, l.name, t.sort_order, t.name
                """, new MapSqlParameterSource("t", tenantId), (rs, n) -> {
            int[] topic = counts.getOrDefault(rs.getString("topic_id"), new int[2]);
            return new SelfPracticeTopicResponse(rs.getString("subject_id"), rs.getString("subject_name"), rs.getString("level_id"),
                    rs.getString("level_name"), rs.getString("topic_id"), rs.getString("topic_name"), topic[0], topic[1],
                    !rs.getBoolean("self_practice_hidden"));
        });
    }

    /** Turns the topics on or off in Tự ôn (a subject or Module toggle sends all its topics); returns how many changed. */
    @Transactional
    public int setVisible(String tenantId, List<String> topicIds, boolean visible) {
        if (topicIds == null || topicIds.isEmpty()) return 0;
        return jdbc.update("""
                update curriculum_topics set self_practice_hidden = :hidden
                where tenant_id = :t and id in (:ids) and self_practice_hidden <> :hidden
                """, new MapSqlParameterSource("t", tenantId).addValue("ids", List.copyOf(topicIds)).addValue("hidden", !visible));
    }
}
