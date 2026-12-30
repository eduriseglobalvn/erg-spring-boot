package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.lms.LmsStatePolicy;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** The streak many students see now, in one statement; split out of {@link StudentPetService} to keep it under the size limit. */
final class PetStreaks {

    /**
     * The stored streak of each student and, one row per day, the days since its last day on which work of theirs fell due
     * unsubmitted: the PET's own open-days rule with dueOnly, for many students at once. Params t, ids, today, zone, states.
     * Set-based on purpose: the earlier form checked every due assignment of the tenant once per student (450 students on
     * production: 735 ms and 704,923 blocks; this form 9 ms and 5,841). The due assignments are read once, each student's own
     * are found through their recipient rows or their class, and only those are checked for a hand-in.
     */
    static final String STREAKS = """
            with pets as materialized (
                select p.tenant_id, p.student_id, p.streak, p.streak_day
                from student_pet p
                where p.tenant_id = :t and p.student_id in (:ids) and p.streak > 0 and p.streak_day is not null
            ), asgs as materialized (
                select asg.id, asg.academic_class_id, w.day,
                       lower(coalesce(asg.recipient_mode, 'class')) = 'class'
                         and not exists (select 1 from assignment_recipients r
                                         where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id) as whole_class
                from lms_assignments asg
                cross join lateral (select cast(timezone(:zone, asg.due_at) as date) as day) w
                where asg.tenant_id = :t and asg.due_at is not null
                  and lower(asg.status) in ('assigned', 'active', 'published')
                  and asg.due_at >= cast((select min(streak_day) from pets) + 1 as timestamp) at time zone :zone
                  and asg.due_at < cast(:today as timestamp) at time zone :zone
                  and coalesce(asg.start_at, asg.created_at) < cast(w.day + 1 as timestamp) at time zone :zone
            ), mine as materialized (
                select p.student_id, p.streak_day, r.assignment_id as id
                from pets p
                join assignment_recipients r on r.tenant_id = p.tenant_id and r.student_id = p.student_id
                union
                select p.student_id, p.streak_day, a.id
                from pets p
                join lms_students st on st.tenant_id = p.tenant_id and st.id = p.student_id
                join asgs a on a.whole_class and a.academic_class_id = st.academic_class_id
            ), due as (
                select distinct m.student_id, a.day
                from mine m
                join asgs a on a.id = m.id and a.day > m.streak_day
                where not exists (select 1 from lms_attempts t
                                  where t.tenant_id = :t and t.assignment_id = a.id and t.student_id = m.student_id
                                    and t.submitted_at < cast(a.day + 1 as timestamp) at time zone :zone
                                    and lower(t.status) in (:states) and coalesce(t.submitted_count, 0) > 0)
            )
            select p.student_id, p.streak, p.streak_day, due.day
            from pets p
            left join due on due.student_id = p.student_id
            """;

    private PetStreaks() { }

    static Map<String, Integer> shown(NamedParameterJdbcTemplate jdbc, RankSeasons seasons, Clock clock, String tenantId,
            Collection<String> studentIds) {
        if (studentIds.isEmpty()) return Map.of();
        LocalDate today = LocalDate.now(clock.withZone(LeaderboardXp.ZONE));
        Map<String, Integer> stored = new HashMap<>();
        Map<String, LocalDate> last = new HashMap<>();
        Map<String, Set<LocalDate>> due = new HashMap<>();
        jdbc.query(STREAKS, new MapSqlParameterSource("t", tenantId).addValue("ids", studentIds).addValue("today", today)
                .addValue("zone", LeaderboardXp.ZONE.getId()).addValue("states", LmsStatePolicy.completedAttemptStates()), rs -> {
            String id = rs.getString("student_id");
            stored.put(id, rs.getInt("streak"));
            last.put(id, rs.getObject("streak_day", LocalDate.class));
            LocalDate day = rs.getObject("day", LocalDate.class);
            if (day != null) due.computeIfAbsent(id, key -> new HashSet<>()).add(day);
        });
        if (!due.isEmpty()) {
            // Days in a PET pause never break the streak, as in append().
            List<RankSeasons.Pause> pauses = seasons.pauses(tenantId, RankSeasons.PET);
            due.values().forEach(days -> days.removeIf(d -> RankSeasons.touches(pauses, d.atStartOfDay(LeaderboardXp.ZONE).toInstant(),
                    d.plusDays(1).atStartOfDay(LeaderboardXp.ZONE).toInstant())));
        }
        Map<String, Integer> shown = new HashMap<>();
        stored.forEach((id, streak) -> {
            LocalDate day = last.get(id);
            if (day.equals(today) || PetEngine.keepsStreak(day, today, due.getOrDefault(id, Set.of()))) shown.put(id, streak);
        });
        return shown;
    }
}
