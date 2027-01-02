package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Event;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.SelfPracticeParts;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Rank v7 (owner, 02/01/2027, #201): a promotion-series game is a whole topic, no longer one piece of work. The hand-in (or missed
 * deadline) that leaves nothing of the topic's assigned work open is the game, scored by the average of the topic's work since its last
 * game (missed is 0). Self-study is a game once every part of the topic is done, so a student without new assignments is not stuck
 * (#272). Results a series already has stay: only hand-ins from {@link #V7_START} on are counted this way.
 */
final class RankTopicGames {

    /** A Monday, like {@link RankTopicXp#V5_START}. */
    static final Instant V7_START = LocalDate.of(2027, 1, 11).atStartOfDay(LeaderboardXp.ZONE).toInstant();

    /** One assignment of the student: open from {@code openedAt} until handed in or {@link RankEngine#MISSED_AFTER} past {@code dueAt}. */
    record Work(String id, String topic, Instant openedAt, Instant dueAt, Instant handedIn) {
        boolean openAt(Instant at) {
            return !openedAt.isAfter(at) && (handedIn == null || handedIn.isAfter(at))
                    && (dueAt == null || dueAt.plus(RankEngine.MISSED_AFTER).isAfter(at));
        }
    }

    /** The topic of a self-study quiz and the "quiz|part" keys that make it whole. */
    record Practice(String topic, Set<String> parts) { }

    private final NamedParameterJdbcTemplate jdbc;

    RankTopicGames(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    static boolean applies(Event event) {
        return !event.at().isBefore(V7_START);
    }

    /** Fact key of each game among {@code events} (all facts of the season) -> its score out of 10. */
    static Map<String, Double> games(List<Event> events, Collection<Work> assigned, Map<String, String> practiceWork, Map<String, Practice> practices) {
        Map<String, Work> works = assigned.stream().collect(Collectors.toMap(Work::id, w -> w, (a, b) -> a));
        Map<String, List<Work>> topics = assigned.stream().collect(Collectors.groupingBy(Work::topic));
        Map<String, List<Double>> done = new HashMap<>();
        Map<String, Map<String, Double>> parts = new HashMap<>();
        Set<String> missed = new HashSet<>();
        events.stream().filter(e -> "MISSED".equals(e.kind()) && !applies(e)).forEach(e -> missed.add(e.assignmentId()));
        Map<String, Double> games = new HashMap<>();
        List<Event> ordered = events.stream().filter(RankTopicGames::applies)
                .sorted(Comparator.comparing(Event::at).thenComparing(Event::assignmentId).thenComparing(Event::kind)).toList();
        for (Event event : ordered) {
            if ("PRACTICE".equals(event.kind())) {
                String work = practiceWork.get(event.assignmentId());
                Practice practice = work == null ? null : practices.get(work.substring(0, work.lastIndexOf('|')));
                if (practice == null || !event.better()) continue;
                Map<String, Double> scores = parts.computeIfAbsent(practice.topic(), k -> new HashMap<>());
                // Part 0: the quiz was handed in whole.
                String whole = work.endsWith("|0") ? work.substring(0, work.length() - 1) : null;
                practice.parts().stream().filter(p -> whole == null ? p.equals(work) : p.startsWith(whole))
                        .forEach(p -> scores.merge(p, event.score10(), Math::max));
                if (practice.parts().isEmpty() || !scores.keySet().containsAll(practice.parts())) continue;
                games.put(StudentRankService.factKey(event), average(scores.values()));
                scores.clear();
            } else if (!"REDO".equals(event.kind()) && !missed.contains(event.assignmentId())) {
                if ("MISSED".equals(event.kind())) missed.add(event.assignmentId());
                Work work = works.get(event.assignmentId());
                String topic = work == null ? event.assignmentId() : work.topic();
                List<Double> scores = done.computeIfAbsent(topic, k -> new ArrayList<>());
                scores.add(event.score10());
                if (topics.getOrDefault(topic, List.of()).stream().anyMatch(w -> !w.id().equals(event.assignmentId()) && w.openAt(event.at()))) continue;
                games.put(StudentRankService.factKey(event), average(scores));
                scores.clear();
            }
        }
        return games;
    }

    private static double average(Collection<Double> scores) {
        return scores.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    /**
     * {@link #games} of one student at {@code tier}. Below the first tier with a series nothing is read: no hand-ins of one run climb the
     * four divisions up to a series.
     */
    Map<String, Double> of(String tenantId, String studentId, String tier, List<Event> events, Map<String, String> practiceWork) {
        if (RankEngine.LADDER.indexOf(tier) < RankEngine.LADDER.indexOf(RankEngine.SERIES_FROM)) return Map.of();
        List<Event> counted = events.stream().filter(RankTopicGames::applies).toList();
        List<String> ids = counted.stream().filter(e -> "SUBMIT".equals(e.kind()) || "MISSED".equals(e.kind())).map(Event::assignmentId).distinct().toList();
        List<String> quizIds = counted.stream().filter(e -> "PRACTICE".equals(e.kind())).map(e -> practiceWork.get(e.assignmentId()))
                .filter(Objects::nonNull).map(w -> w.substring(0, w.lastIndexOf('|'))).distinct().toList();
        return games(counted.isEmpty() ? List.of() : events, ids.isEmpty() ? List.of() : assigned(tenantId, studentId, ids), practiceWork,
                quizIds.isEmpty() ? Map.of() : practices(tenantId, quizIds));
    }

    /** The student's assignments in the topics of {@code ids}; one whose quiz has no topic stands alone. */
    private List<Work> assigned(String tenantId, String studentId, List<String> ids) {
        return jdbc.query("""
                select a.id, coalesce(q.category_id, 'quiz:' || a.quiz_id, a.id) as topic, greatest(a.start_at, a.created_at) as opened_at, a.due_at,
                       (select min(h.submitted_at) from lms_attempts h
                        where h.tenant_id = a.tenant_id and h.assignment_id = a.id and h.student_id = s.id
                          and lower(h.status) in (:states) and coalesce(h.submitted_count, 0) > 0) as handed_in
                from lms_assignments a
                join lms_students s on s.tenant_id = a.tenant_id and s.id = :s
                left join lms_quizzes q on q.tenant_id = a.tenant_id and q.id = a.quiz_id
                where a.tenant_id = :t and lower(a.status) in ('assigned', 'active', 'published')
                  and coalesce(q.category_id, 'quiz:' || a.quiz_id, a.id) in (
                      select coalesce(oq.category_id, 'quiz:' || o.quiz_id, o.id) from lms_assignments o
                      left join lms_quizzes oq on oq.tenant_id = o.tenant_id and oq.id = o.quiz_id
                      where o.tenant_id = :t and o.id in (:ids))
                  and (exists (select 1 from assignment_recipients r where r.tenant_id = a.tenant_id and r.assignment_id = a.id and r.student_id = s.id)
                       or a.academic_class_id = s.academic_class_id and lower(coalesce(a.recipient_mode, 'class')) = 'class'
                       and not exists (select 1 from assignment_recipients r where r.tenant_id = a.tenant_id and r.assignment_id = a.id))
                """, new MapSqlParameterSource("t", tenantId).addValue("s", studentId).addValue("ids", ids)
                .addValue("states", LmsStatePolicy.completedAttemptStates()), (rs, n) -> new Work(rs.getString("id"), rs.getString("topic"),
                instant(rs.getObject("opened_at", OffsetDateTime.class)), instant(rs.getObject("due_at", OffsetDateTime.class)),
                instant(rs.getObject("handed_in", OffsetDateTime.class))));
    }

    private static Instant instant(OffsetDateTime at) {
        return at == null ? null : at.toInstant();
    }

    /** Each quiz of {@code quizIds} with its topic's parts: those of every self-study quiz of the topic (the bank of {@link RankModuleBudget}). */
    private Map<String, Practice> practices(String tenantId, List<String> quizIds) {
        Map<String, String> topicOf = new HashMap<>();
        Map<String, Set<String>> parts = new HashMap<>();
        jdbc.query("""
                select q.id, coalesce(q.category_id, q.id) as topic, count(vq.id) as questions, %s as roomy
                from lms_quizzes q
                join quiz_versions v on v.tenant_id = q.tenant_id and v.quiz_id = q.id and v.is_active
                left join quiz_version_questions vq on vq.quiz_version_id = v.id
                left join curriculum_topics t on t.tenant_id = q.tenant_id and t.id = q.category_id
                where q.tenant_id = :t and (q.id in (:ids) or q.category_id in (
                        select o.category_id from lms_quizzes o where o.tenant_id = :t and o.id in (:ids) and o.category_id is not null)
                    and q.deleted_at is null and coalesce(q.kind, 'train') <> 'test' and (q.portal is null or q.portal <> 'teacher')
                    and not q.off_curriculum)
                group by q.id, q.category_id, q.created_at, t.id, t.created_at
                """.formatted(SelfPracticeParts.ROOMY_SQL), new MapSqlParameterSource("t", tenantId).addValue("ids", quizIds), rs -> {
            String quiz = rs.getString("id");
            topicOf.put(quiz, rs.getString("topic"));
            Set<String> keys = parts.computeIfAbsent(rs.getString("topic"), k -> new HashSet<>());
            int count = SelfPracticeParts.count(rs.getInt("questions"), rs.getBoolean("roomy"));
            for (int part = 1; part <= count; part++) keys.add(quiz + "|" + part);
        });
        Map<String, Practice> result = new HashMap<>();
        topicOf.forEach((quiz, topic) -> result.put(quiz, new Practice(topic, parts.get(topic))));
        return result;
    }
}
