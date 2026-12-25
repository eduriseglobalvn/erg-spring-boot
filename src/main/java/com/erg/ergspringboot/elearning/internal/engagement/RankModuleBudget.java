package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Prices rank events by their topic's share of the Module XP (#269). */
final class RankModuleBudget {

    private final NamedParameterJdbcTemplate jdbc;

    RankModuleBudget(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Records the quiz of {@code rs} and {@code bestBefore} for {@code event}, for {@link #price}. */
    static Event tag(Map<Event, Object[]> topics, ResultSet rs, Event event, double bestBefore) throws SQLException {
        topics.put(event, new Object[] {rs.getString("quiz_id"), bestBefore});
        return event;
    }

    /** Each event in {@code topics} (its quiz and best-before ratio) priced by its topic; a MISSED keeps its price. */
    void price(String tenantId, List<Event> events, Map<Event, Object[]> topics) {
        List<String> quizIds = topics.values().stream().map(t -> (String) t[0]).filter(Objects::nonNull).distinct().toList();
        Map<String, Integer> moduleQuestions = moduleQuestions(tenantId, quizIds);
        events.replaceAll(e -> {
            Object[] t = topics.get(e);
            if (t == null || "MISSED".equals(e.kind())) return e;
            Integer module = t[0] == null ? null : moduleQuestions.get((String) t[0]);
            return e.withTopic(RankTopicXp.topicXp(e.total(), module), (double) t[1]);
        });
    }

    /** The XP a whole hand-in of {@code quizId} is worth under Rank V3: its questions' share of the Module's, or the fallback when unknown. */
    int topicXp(String tenantId, String quizId) {
        if (quizId == null) return RankTopicXp.TOPIC_XP_FALLBACK;
        Integer total = jdbc.queryForObject("""
                select count(vq.id) from quiz_versions v join quiz_version_questions vq on vq.quiz_version_id = v.id
                where v.tenant_id = :t and v.quiz_id = :q and v.is_active
                """, new MapSqlParameterSource("t", tenantId).addValue("q", quizId), Integer.class);
        int xp = RankTopicXp.topicXp(total, moduleQuestions(tenantId, List.of(quizId)).get(quizId));
        return xp > 0 ? xp : RankTopicXp.TOPIC_XP_FALLBACK;
    }

    /**
     * Questions of each quiz's Module (#269): the active-version questions of the Tu on bank quizzes of the same curriculum
     * level whose topic is not hidden. A quiz with no level is left out.
     */
    Map<String, Integer> moduleQuestions(String tenantId, List<String> quizIds) {
        Map<String, Integer> result = new HashMap<>();
        if (quizIds.isEmpty()) return result;
        jdbc.query("""
                select q.id, m.questions
                from lms_quizzes q
                join (select b.level_id, count(vq.id) as questions
                      from lms_quizzes b
                      join curriculum_topics t on t.tenant_id = b.tenant_id and t.id = b.category_id and not t.self_practice_hidden
                      join quiz_versions v on v.tenant_id = b.tenant_id and v.quiz_id = b.id and v.is_active
                      left join quiz_version_questions vq on vq.quiz_version_id = v.id
                      where b.tenant_id = :t and b.deleted_at is null and coalesce(b.kind, 'train') <> 'test'
                        and (b.portal is null or b.portal <> 'teacher') and not b.off_curriculum and b.level_id is not null
                      group by b.level_id) m on m.level_id = q.level_id
                where q.tenant_id = :t and q.id in (:ids)
                """, new MapSqlParameterSource("t", tenantId).addValue("ids", quizIds),
                rs -> { result.put(rs.getString(1), rs.getInt(2)); });
        return result;
    }

    /** "quizId|part" -> self-study XP the ledger paid this Vietnam week, without event XP: what {@link RankTopicXp#practiceOwed} takes off. */
    Map<String, Integer> practicePaidThisWeek(MapSqlParameterSource key) {
        Map<String, Integer> paid = new HashMap<>();
        jdbc.query("""
                select a.quiz_id, coalesce(cast(a.policy_snapshot ->> 'part' as integer), 0) as part, c.delta, c.reasons
                from student_rank_lp_change c
                join lms_attempts a on a.tenant_id = c.tenant_id and a.id = c.assignment_id
                where c.tenant_id = :t and c.student_id = :s and c.season_key = :k and c.kind = 'PRACTICE'
                  and date_trunc('week', c.at at time zone 'Asia/Ho_Chi_Minh') = date_trunc('week', now() at time zone 'Asia/Ho_Chi_Minh')
                """, key, (ResultSet rs) -> {
            int event = RankEngine.parseReasons(rs.getString("reasons")).stream().filter(r -> "EVENT_BONUS".equals(r.reason()))
                    .mapToInt(RankEngine.Reason::delta).sum();
            paid.merge(rs.getString("quiz_id") + "|" + rs.getInt("part"), rs.getInt("delta") - event, Integer::sum);
        });
        return paid;
    }
}
