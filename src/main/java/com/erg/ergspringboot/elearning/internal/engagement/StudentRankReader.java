package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankBoardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpChangeResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankLpReasonResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankMoveResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankSeasonResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankResponse;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.State;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The student's own rank and their school + grade board (V213). */
@Service
public class StudentRankReader {

    static final int RECENT_CHANGES = 20;
    static final int MAX_BOARD = 200;

    private static final String LADDER_SQL = RankEngine.LADDER.stream().map(t -> "'" + t + "'").collect(Collectors.joining(",", "array[", "]"));

    /** The ranked students of a school + grade in the season, competition-ranked by (tier, division, LP). Hidden ones keep their seat. */
    private static final String BOARD = """
            with board as (
                select r.student_id, s.full_name, r.tier_key, r.division, r.lp, coalesce(s.leaderboard_hidden, false) as hidden,
                       case when fc.student_id is not null then fc.tier_key else r.tier_key end as frame_key,
                       rank() over (order by array_position(%1$s, r.tier_key) desc, coalesce(r.division, 0), r.lp desc) as rank,
                       -- Challenger has exactly CHALLENGER_SEATS seats: ties are broken by student id.
                       row_number() over (order by array_position(%1$s, r.tier_key) desc, coalesce(r.division, 0), r.lp desc,
                                          r.student_id) as seat,
                       count(*) over () as size
                from student_rank r
                join lms_students s on s.tenant_id = r.tenant_id and s.id = r.student_id
                join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                left join student_frame_choice fc on fc.tenant_id = r.tenant_id and fc.student_id = r.student_id
                where r.tenant_id = :t and r.season_key = :k and r.tier_key is not null
                  and c.school_id = :school and c.grade = :grade
                  and (s.status is null or lower(s.status) in ('active', 'enrolled'))
            )
            """.formatted(LADDER_SQL);

    private final LmsStudentIdentityLookup identities;
    private final NamedParameterJdbcTemplate jdbc;

    public StudentRankReader(LmsStudentIdentityLookup identities, JdbcTemplate jdbc) {
        this.identities = identities;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Transactional(readOnly = true)
    public StudentRankResponse myRank(String tenantId, String userId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        Season season = Season.at(Instant.now());
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId()).addValue("k", season.key());
        State state = jdbc.query("""
                select tier_key, division, lp, placement_remaining, shield_remaining from student_rank
                where tenant_id = :t and student_id = :s and season_key = :k
                """, key, rs -> rs.next() ? new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3),
                RankEngine.PLACEMENT_GAMES - rs.getInt(4), 0, rs.getInt(5)) : null);
        if (state == null) {
            // Not written yet this season (the sweep adds roll-overs within 15 minutes): show what it will be.
            State previous = jdbc.query("""
                    select tier_key, division, lp from student_rank where tenant_id = :t and student_id = :s and season_key = :p
                    """, new MapSqlParameterSource(key.getValues()).addValue("p", season.previous().key()),
                    rs -> rs.next() ? new State(rs.getString(1), (Integer) rs.getObject(2), rs.getInt(3), 0, 0, 0) : null);
            state = RankEngine.seasonStart(previous);
        }
        Integer gradeRank = null;
        Integer seat = null;
        int gradeSize = 0;
        StudentTierService.Cohort cohort = cohortOf(tenantId, student.studentId());
        if (cohort != null) {
            MapSqlParameterSource board = new MapSqlParameterSource(key.getValues()).addValue("school", cohort.schoolId()).addValue("grade", cohort.grade());
            gradeSize = jdbc.queryForObject(BOARD + "select count(*) from board", board, Integer.class);
            int[] row = jdbc.query(BOARD + "select rank, seat from board where student_id = :s", board,
                    rs -> rs.next() ? new int[] {rs.getInt(1), rs.getInt(2)} : null);
            if (row != null) {
                gradeRank = row[0];
                seat = row[1];
            }
        }
        boolean challenger = RankEngine.TOP.equals(state.tier()) && seat != null && seat <= RankEngine.CHALLENGER_SEATS;
        return new StudentRankResponse(state.tier(), state.division(), state.lp(), state.placementRemaining(), challenger,
                state.placing() ? null : gradeRank, gradeSize, state.shield(), season(season), recentChanges(key), pendingMove(key));
    }

    /** Top {@code limit} of the viewer's school + grade, plus the viewer's own row; a hidden student only sees themself. */
    @Transactional(readOnly = true)
    public List<RankBoardEntryResponse> gradeRankBoard(String tenantId, String userId, Integer limit) {
        StudentIdentity student = requireStudent(tenantId, userId);
        StudentTierService.Cohort cohort = cohortOf(tenantId, student.studentId());
        if (cohort == null) return List.of();
        int size = Math.max(1, Math.min(MAX_BOARD, limit == null ? 50 : limit));
        MapSqlParameterSource params = new MapSqlParameterSource("t", tenantId).addValue("s", student.studentId())
                .addValue("k", Season.at(Instant.now()).key()).addValue("school", cohort.schoolId()).addValue("grade", cohort.grade())
                .addValue("limit", size);
        List<RankBoardEntryResponse> entries = new ArrayList<>(jdbc.query(BOARD + """
                select * from board
                where student_id = :s or (not hidden and not exists (select 1 from board v where v.student_id = :s and v.hidden))
                order by seat limit :limit
                """, params, (rs, n) -> entry(rs, student.studentId())));
        if (entries.stream().noneMatch(RankBoardEntryResponse::isViewer)) {
            entries.addAll(jdbc.query(BOARD + "select * from board where student_id = :s", params, (rs, n) -> entry(rs, student.studentId())));
        }
        return entries;
    }

    /** Marks the move (and every earlier one of its season) as seen; false when it is not the viewer's. */
    @Transactional
    public boolean acknowledgeMove(String tenantId, String userId, String moveId) {
        StudentIdentity student = requireStudent(tenantId, userId);
        return jdbc.update("""
                update student_rank r set moves_seen_until = greatest(coalesce(r.moves_seen_until, '-infinity'::timestamptz), m.at)
                from student_rank_move m
                where m.id = :id and m.tenant_id = r.tenant_id and m.student_id = r.student_id and m.season_key = r.season_key
                  and r.tenant_id = :t and r.student_id = :s
                """, Map.of("id", moveId == null ? "" : moveId, "t", tenantId, "s", student.studentId())) > 0;
    }

    private List<RankLpChangeResponse> recentChanges(MapSqlParameterSource key) {
        return jdbc.query("""
                select c.id, c.delta, c.reasons, c.assignment_id, a.title, c.at, c.lp_after, c.tier_key, c.division
                from student_rank_lp_change c
                left join lms_assignments a on a.tenant_id = c.tenant_id and a.id = c.assignment_id
                where c.tenant_id = :t and c.student_id = :s and c.season_key = :k
                order by c.at desc, c.id desc limit %d
                """.formatted(RECENT_CHANGES), key, (rs, n) -> new RankLpChangeResponse(rs.getString("id"), rs.getInt("delta"),
                RankEngine.parseReasons(rs.getString("reasons")).stream().map(r -> new RankLpReasonResponse(r.reason(), r.delta())).toList(),
                rs.getString("assignment_id"), rs.getString("title"), time(rs, "at"), rs.getInt("lp_after"), rs.getString("tier_key"),
                (Integer) rs.getObject("division")));
    }

    /** The newest move of the season after the last acknowledged one. */
    private RankMoveResponse pendingMove(MapSqlParameterSource key) {
        return jdbc.query("""
                select m.* from student_rank_move m
                where m.tenant_id = :t and m.student_id = :s and m.season_key = :k
                  and m.at > coalesce((select r.moves_seen_until from student_rank r
                                       where r.tenant_id = :t and r.student_id = :s and r.season_key = :k), '-infinity'::timestamptz)
                order by m.at desc, m.id desc limit 1
                """, key, rs -> rs.next() ? new RankMoveResponse(rs.getString("id"), rs.getString("kind"), rs.getString("from_key"),
                (Integer) rs.getObject("from_division"), rs.getString("to_key"), (Integer) rs.getObject("to_division"), time(rs, "at")) : null);
    }

    private static RankBoardEntryResponse entry(ResultSet rs, String viewerId) throws SQLException {
        String tier = rs.getString("tier_key");
        int rank = rs.getInt("rank");
        return new RankBoardEntryResponse(rank, rs.getString("student_id"), rs.getString("full_name"), tier, (Integer) rs.getObject("division"),
                rs.getInt("lp"), RankEngine.TOP.equals(tier) && rs.getInt("seat") <= RankEngine.CHALLENGER_SEATS,
                viewerId.equals(rs.getString("student_id")), rs.getString("frame_key"));
    }

    private static RankSeasonResponse season(Season season) {
        return new RankSeasonResponse(season.key(), season.label(), season.startsOn().toString(), season.endsOn().toString());
    }

    private static String time(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).atZoneSameInstant(LeaderboardXp.ZONE).toOffsetDateTime().toString();
    }

    private StudentTierService.Cohort cohortOf(String tenantId, String studentId) {
        return jdbc.query("""
                select c.school_id, c.grade from lms_students s
                join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                where s.tenant_id = :t and s.id = :s and c.school_id is not null and c.grade is not null
                """, Map.of("t", tenantId, "s", studentId), rs -> rs.next() ? new StudentTierService.Cohort(tenantId, rs.getString(1), rs.getString(2)) : null);
    }

    private StudentIdentity requireStudent(String tenantId, String userId) {
        StudentIdentity student = identities.byAuthUser(tenantId, userId);
        if (!student.exists()) throw new ResourceNotFoundException("Authenticated student was not found.");
        return student;
    }
}
