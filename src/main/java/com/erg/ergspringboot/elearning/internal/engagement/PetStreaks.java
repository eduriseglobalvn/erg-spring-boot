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
     */
    private static final String STREAKS = """
            select p.student_id, p.streak, p.streak_day, due.day
            from student_pet p
            left join lateral (
                select distinct w.day
                from lms_assignments asg
                cross join lateral (select cast(timezone(:zone, asg.due_at) as date) as day) w
                where asg.tenant_id = p.tenant_id and asg.due_at is not null
                  and lower(asg.status) in ('assigned', 'active', 'published')
                  and asg.due_at >= cast(p.streak_day + 1 as timestamp) at time zone :zone
                  and asg.due_at < cast(:today as timestamp) at time zone :zone
                  and coalesce(asg.start_at, asg.created_at) < cast(w.day + 1 as timestamp) at time zone :zone
                  and (exists (select 1 from assignment_recipients r
                               where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id and r.student_id = p.student_id)
                       or lower(coalesce(asg.recipient_mode, 'class')) = 'class'
                          and not exists (select 1 from assignment_recipients r where r.tenant_id = asg.tenant_id and r.assignment_id = asg.id)
                          and exists (select 1 from lms_students st where st.tenant_id = asg.tenant_id and st.id = p.student_id
                                        and st.academic_class_id = asg.academic_class_id))
                  and not exists (select 1 from lms_attempts a
                                  where a.tenant_id = asg.tenant_id and a.assignment_id = asg.id and a.student_id = p.student_id
                                    and a.submitted_at < cast(w.day + 1 as timestamp) at time zone :zone
                                    and lower(a.status) in (:states) and coalesce(a.submitted_count, 0) > 0)
            ) due on true
            where p.tenant_id = :t and p.student_id in (:ids) and p.streak > 0 and p.streak_day is not null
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
