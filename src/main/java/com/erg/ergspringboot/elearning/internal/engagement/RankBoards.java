package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankBoardEntryResponse;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The rank boards of a grade, ranked once and shared by its students for {@link #TTL} (erg-system#645): every page of the student
 * portal reads "my rank", and each read used to rank the whole grade twice. Shared rows hold nothing about the viewer. A class's test
 * student (preview) sees itself on a board of its own, never kept. Held by this JVM only.
 */
final class RankBoards {

    static final Duration TTL = Duration.ofSeconds(30);
    static final int MAX_BOARD = 200;

    private static final String LADDER_SQL = RankEngine.LADDER.stream().map(t -> "'" + t + "'").collect(Collectors.joining(",", "array[", "]"));

    /** The ranked students of a school + grade in the season, competition-ranked by (tier, division, LP). Hidden ones keep their seat. */
    private static final String GRADE = board("c.school_id = :school and c.grade = :grade");
    /** The grade in every school of the tenant ("Xếp hạng hệ thống"); Thách đấu seats stay per school. */
    private static final String SYSTEM = board("c.grade = :grade");
    /** Cao thủ of a grade in every school of the tenant, ranked by XP (Cao thủ has no divisions). */
    private static final String MASTER = board("c.grade = :grade and r.tier_key = '" + RankEngine.TOP + "'");

    private static String board(String where) {
        return """
            select r.student_id, s.full_name, r.tier_key, r.division, r.lp, coalesce(s.leaderboard_hidden, false) as hidden,
                   case when fc.student_id is not null then fc.tier_key else r.tier_key end as frame_key,
                   c.id as class_id, c.name as class_name, u.name as school_name,
                   rank() over (order by array_position(%1$s, r.tier_key) desc, coalesce(r.division, 0), r.lp desc) as rank,
                   -- Challenger has exactly RankSeats.CHALLENGER_SEATS seats per school + grade: ties are broken by student id.
                   row_number() over (partition by c.school_id order by array_position(%1$s, r.tier_key) desc, coalesce(r.division, 0),
                                      r.lp desc, r.student_id) as seat
            from student_rank r
            join lms_students s on s.tenant_id = r.tenant_id and s.id = r.student_id
            join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
            left join education_units u on u.tenant_id = c.tenant_id and u.id = c.school_id
            left join student_frame_choice fc on fc.tenant_id = r.tenant_id and fc.student_id = r.student_id
            where r.tenant_id = :t and r.season_key = :k and r.tier_key is not null
              and %2$s
              and (s.status is null or lower(s.status) in ('active', 'enrolled'))
              -- a class's test student (preview) holds no seat; it sees itself (:self) on its own board only
              and (not s.preview or s.id = :self)
            -- (rank, student id) is the seat order within one school, and a stable order across schools
            order by rank, r.student_id
            """.formatted(LADDER_SQL, where);
    }

    /** One ranked student. */
    record Seat(String studentId, String name, String tier, Integer division, int lp, boolean hidden, String frameKey, String classId,
            String className, String schoolName, int rank, int seat) {
        Seat ranked(int value) {
            return new Seat(studentId, name, tier, division, lp, hidden, frameKey, classId, className, schoolName, value, seat);
        }
    }

    record Viewer(String tenantId, String studentId, String schoolId, String grade, String classId, boolean preview) { }

    private final NamedParameterJdbcTemplate jdbc;
    // Weight = students of a board, as for the class boards.
    private final Cache<String, List<Seat>> kept = Caffeine.newBuilder().expireAfterWrite(TTL).maximumWeight(200_000)
            .<String, List<Seat>>weigher((key, board) -> board.size() + 1).build();
    private volatile boolean keep = true;

    RankBoards(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Null without a class that has a school and a grade: such a student is on no board. */
    Viewer viewer(String tenantId, String studentId) {
        return jdbc.query("""
                select c.school_id, c.grade, c.id, s.preview from lms_students s
                join academic_classes c on c.tenant_id = s.tenant_id and c.id = s.academic_class_id
                where s.tenant_id = :t and s.id = :s and c.school_id is not null and c.grade is not null
                """, new MapSqlParameterSource("t", tenantId).addValue("s", studentId), rs -> !rs.next() ? null
                : new Viewer(tenantId, studentId, rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)));
    }

    List<Seat> grade(Viewer viewer, String season) {
        return board("GRADE|" + viewer.schoolId(), GRADE, viewer, season);
    }

    List<Seat> system(Viewer viewer, String season) {
        return board("SYSTEM", SYSTEM, viewer, season);
    }

    List<Seat> master(Viewer viewer, String season) {
        return board("MASTER", MASTER, viewer, season);
    }

    /** The viewer's class only (owner, 08/12/2026: "Rank lớp"); ranked inside the class, seats stay those of the school + grade. */
    List<Seat> schoolClass(Viewer viewer, String season) {
        List<Seat> members = new ArrayList<>();
        int rank = 0;
        int gradeRank = 0;
        for (Seat seat : grade(viewer, season)) {
            if (!viewer.classId().equals(seat.classId())) continue;
            if (seat.rank() != gradeRank) rank = members.size() + 1; // equals keep the rank of the first of them
            gradeRank = seat.rank();
            members.add(seat.ranked(rank));
        }
        return members;
    }

    static Seat own(List<Seat> board, String studentId) {
        for (Seat seat : board) if (seat.studentId().equals(studentId)) return seat;
        return null;
    }

    /**
     * Top {@code limit} as this viewer sees it, plus the viewer's own row; a hidden viewer only sees themself. Hidden others are left
     * out, or with {@code anonymous} kept as rows without anything that identifies them.
     */
    static List<RankBoardEntryResponse> shown(List<Seat> board, String viewerId, Integer limit, boolean anonymous) {
        int size = Math.max(1, Math.min(MAX_BOARD, limit == null ? 50 : limit));
        Seat own = own(board, viewerId);
        List<RankBoardEntryResponse> entries = new ArrayList<>();
        for (Seat seat : board) {
            if (entries.size() == size) break;
            if (seat == own || !(own != null && own.hidden()) && (anonymous || !seat.hidden())) entries.add(entry(seat, entries.size(), seat == own));
        }
        if (own != null && entries.stream().noneMatch(RankBoardEntryResponse::isViewer)) entries.add(entry(own, 0, true));
        return entries;
    }

    /** {@code row}: position in the result, so an anonymous row gets a key unique within the board. */
    private static RankBoardEntryResponse entry(Seat seat, int row, boolean viewer) {
        boolean challenger = RankSeats.challenger(seat.tier(), seat.seat());
        boolean grandmaster = RankSeats.grandmaster(seat.tier(), seat.seat());
        if (seat.hidden() && !viewer) {
            return new RankBoardEntryResponse(seat.rank(), "hidden-" + row, "", seat.tier(), seat.division(), seat.lp(), challenger, false,
                    null, null, null, true, grandmaster);
        }
        return new RankBoardEntryResponse(seat.rank(), seat.studentId(), seat.name(), seat.tier(), seat.division(), seat.lp(), challenger, viewer,
                seat.frameKey(), seat.schoolName(), seat.className(), seat.hidden(), grandmaster);
    }

    private List<Seat> board(String scope, String sql, Viewer viewer, String season) {
        if (viewer.preview() || !keep) return read(sql, viewer, season, viewer.preview() ? viewer.studentId() : "");
        return kept.get(viewer.tenantId() + "|" + season + "|" + viewer.grade() + "|" + scope, key -> read(sql, viewer, season, ""));
    }

    private List<Seat> read(String sql, Viewer viewer, String season, String self) {
        return jdbc.query(sql, new MapSqlParameterSource("t", viewer.tenantId()).addValue("k", season).addValue("school", viewer.schoolId())
                .addValue("grade", viewer.grade()).addValue("self", self), (rs, n) -> new Seat(rs.getString("student_id"), rs.getString("full_name"),
                rs.getString("tier_key"), (Integer) rs.getObject("division"), rs.getInt("lp"), rs.getBoolean("hidden"), rs.getString("frame_key"),
                rs.getString("class_id"), rs.getString("class_name"), rs.getString("school_name"), rs.getInt("rank"), rs.getInt("seat")));
    }

    /** Drops the tenant's boards now and again after the commit: a read in between would keep the old rows. */
    void evict(String tenantId) {
        Runnable evict = () -> kept.asMap().keySet().removeIf(key -> key.startsWith(tenantId + "|"));
        evict.run();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict.run();
                }
            });
        }
    }

    void keep(boolean value) {
        keep = value;
        kept.invalidateAll();
    }
}
