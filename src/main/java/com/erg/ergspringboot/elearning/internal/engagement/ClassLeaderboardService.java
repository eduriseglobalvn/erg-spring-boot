package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassLeaderboardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassLeaderboardResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassRankStudentResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.LeaderboardClassResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.LeaderboardMeResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentRankHistoryResponse;
import com.erg.ergspringboot.elearning.internal.engagement.LeaderboardXp.Period;
import com.erg.ergspringboot.elearning.internal.engagement.LeaderboardXp.Scope;
import com.erg.ergspringboot.elearning.internal.engagement.LeaderboardXp.Window;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.text.Collator;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * "Thi đua" board: students ranked by XP ({@link LeaderboardXp}) for a week, month or term, within their class or
 * their whole grade. Scores are never returned. Students with no XP in the period are listed last without a rank.
 * A student who hid themselves is left out for classmates but still sees their own row. Managers are scoped like
 * discussion moderators and see every student of the class.
 */
@Service
public class ClassLeaderboardService {

    private static final String CLASS_ROWS = "select c.id, c.name, c.leaderboard_enabled, c.grade, c.academic_year, "
            + "(select u.name from education_units u where u.id = c.school_id and u.tenant_id = c.tenant_id) as school_name "
            + "from academic_classes c where c.tenant_id = :tenantId";

    /** Every member, the class's hidden test student (preview) included: for cache eviction only. */
    private static final String ALL_MEMBERS = """
            select s.id, s.full_name, s.auth_user_id, s.leaderboard_hidden from lms_students s
            where s.tenant_id = :tenantId
              and (s.status is null or lower(s.status) in ('active', 'enrolled'))
              and (s.academic_class_id in (:classIds)
                   or exists (select 1 from lms_student_enrollments e
                              where e.tenant_id = s.tenant_id and e.student_id = s.id
                                and e.class_id in (:classIds) and upper(e.status) = 'ENROLLED'))
            """;

    /** Members anyone else sees: a test student (preview) is left out, except on the board it views itself ({@code selfId}). */
    private static final String MEMBERS = ALL_MEMBERS + " and (not s.preview or s.id = :selfId)";

    /**
     * First hand-in with at least one answer of each assignment (a retake or a blank one earns nothing), from {@code since}: only the
     * hand-ins of the period are read, and one with an earlier hand-in before the period is no first.
     */
    static final String HAND_INS = """
            select distinct on (a.student_id, a.assignment_id)
                a.student_id, a.submitted_at, a.total_questions,
                (not a.late and (asg.due_at is null or a.submitted_at <= asg.due_at)) as before_deadline
            from lms_attempts a
            join lms_assignments asg on asg.tenant_id = a.tenant_id and asg.id = a.assignment_id
            where a.tenant_id = :tenantId and a.student_id in (:studentIds)
              and a.submitted_at >= :since and lower(a.status) in (:states)
              and coalesce(a.submitted_count, 0) > 0
              and not exists (select 1 from lms_attempts e
                              where e.tenant_id = a.tenant_id and e.student_id = a.student_id and e.assignment_id = a.assignment_id
                                and e.submitted_at < :since and lower(e.status) in (:states) and coalesce(e.submitted_count, 0) > 0)
            order by a.student_id, a.assignment_id, a.submitted_at, a.id
            """;

    /**
     * XP of each student in the rank ledger (StudentRankService) this period, today and in the previous period, added up by the
     * database: the school-year board used to load every row of every student. SEASON_RESET rows carry no XP.
     */
    static final String LEDGER_XP = """
            select student_id,
                   sum(delta) filter (where at >= :start) as xp,
                   sum(delta) filter (where at >= :start and at < :today) as before_today,
                   sum(delta) filter (where at >= :start and at >= :today) as today,
                   sum(delta) filter (where at < :start and at < :previousEnd) as previous
            from student_rank_lp_change
            where tenant_id = :tenantId and student_id in (:studentIds) and at >= :since and kind <> 'SEASON_RESET'
            group by student_id
            """;

    /** Where each student stood on the rank ladder before {@code before}: their last ledger row of the season. */
    private static final String STANDING_BEFORE = """
            select distinct on (student_id) student_id, tier_key, division, lp_after from student_rank_lp_change
            where tenant_id = :tenantId and student_id in (:studentIds) and season_key = :season and at < :before and tier_key is not null
            order by student_id, at desc, id desc
            """;

    /** The student's own class row and, in the same statement, whether they belong to it (1 = hides themselves, 0 = visible, null = not a member). */
    private static final String STUDENT_TARGET = """
            select c.id, c.name, c.leaderboard_enabled, c.grade, c.academic_year,
                   case when c.grade is not null then c.school_id end as grade_school,
                   (select case when s.leaderboard_hidden then 1 else 0 end from lms_students s
                    where s.tenant_id = c.tenant_id and s.id = :studentId
                      and (s.status is null or lower(s.status) in ('active', 'enrolled'))
                      and (s.academic_class_id = c.id
                           or exists (select 1 from lms_student_enrollments e
                                      where e.tenant_id = s.tenant_id and e.student_id = s.id
                                        and e.class_id = c.id and upper(e.status) = 'ENROLLED'))) as self_state,
                   (select s.preview from lms_students s where s.tenant_id = c.tenant_id and s.id = :studentId) as self_preview
            from academic_classes c where c.tenant_id = :tenantId and c.id = :classId
            """;

    private static final Collator VI_COLLATOR = Collator.getInstance(Locale.forLanguageTag("vi"));
    // Weight = members of a board: one tenant needs ~800 class + ~360 grade boards per period, far more than a flat count of 1,000.
    private static final long MAX_BOARD_WEIGHT = 300_000;

    private final ClassroomRepository classrooms;
    private final LmsStudentIdentityLookup identities;
    private final LmsReadCacheInvalidator caches;
    private final StudentTierService tiers;
    private final StudentRankReader ranks;
    private final StudentPetService pets;
    private final NamedParameterJdbcTemplate jdbc;
    // Per instance on purpose: a board holds no per-viewer data (isViewer and "me" are applied after the read), so classmates share it.
    private final Cache<String, Board> boards = Caffeine.newBuilder().expireAfterWrite(Duration.ofSeconds(45))
            .maximumWeight(MAX_BOARD_WEIGHT).<String, Board>weigher((key, board) -> board.ranked().size() + 1).build();

    public ClassLeaderboardService(ClassroomRepository classrooms, LmsStudentIdentityLookup identities,
                                   LmsReadCacheInvalidator caches, JdbcTemplate jdbc, StudentTierService tiers, StudentRankReader ranks,
                                   StudentPetService pets) {
        this.pets = pets;
        this.tiers = tiers;
        this.ranks = ranks;
        this.classrooms = classrooms;
        this.identities = identities;
        this.caches = caches;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /** The student's own class ({@code classId}, when given, must be one of theirs); no entries when switched off. */
    @Transactional(readOnly = true)
    public ClassLeaderboardResponse forStudent(String tenantId, String userId, String classId, String period, String scope) {
        return forStudent(tenantId, userId, classId, period, scope, false);
    }

    /** {@code viewerOnly}: {@code entries} holds just the viewer's own row; ranks and {@code me} still come from the whole board. */
    @Transactional(readOnly = true)
    public ClassLeaderboardResponse forStudent(String tenantId, String userId, String classId, String period, String scope,
                                               boolean viewerOnly) {
        StudentIdentity student = requireStudent(tenantId, userId);
        String id = classId == null || classId.isBlank() ? student.academicClassId() : classId.trim();
        if (id == null || id.isBlank()) throw new ResourceNotFoundException("Authenticated student enrollment was not found.");
        Period boardPeriod = boardPeriod(period);
        Scope boardScope = boardScope(scope);
        // Class row and membership of the requested class itself in one read, so a grade board never opens a classmate class of the same grade.
        record Found(LeaderboardClassResponse target, String gradeSchool, Integer selfState, boolean selfPreview) { }
        Found found = jdbc.query(STUDENT_TARGET, Map.of("tenantId", tenantId, "classId", id, "studentId", student.studentId()),
                rs -> rs.next() ? new Found(new LeaderboardClassResponse(rs.getString("id"), rs.getString("name"),
                        rs.getBoolean("leaderboard_enabled"), rs.getString("grade"), rs.getString("academic_year"), null), rs.getString("grade_school"),
                        (Integer) rs.getObject("self_state"), rs.getBoolean("self_preview")) : null);
        if (found == null) throw new ResourceNotFoundException("Class was not found.");
        if (found.selfState() == null) throw new ForbiddenException("The class is outside the authenticated student's enrollment scope.");
        LeaderboardClassResponse target = found.target();
        boolean selfHidden = found.selfState() == 1;
        if (!target.leaderboardEnabled()) { // a class that shows nothing builds no board
            Window window = LeaderboardXp.window(boardPeriod, ZonedDateTime.now(LeaderboardXp.ZONE));
            return new ClassLeaderboardResponse(target.id(), target.name(), false, boardPeriod.name(), boardScope.name(),
                    window.end().toOffsetDateTime().toString(), selfHidden, List.of(), null);
        }
        // A test student sees itself ranked on a board of its own, never cached, so classmates' boards never hold it.
        String selfId = found.selfPreview() ? student.studentId() : null;
        Board board = selfId == null ? cachedBoard(tenantId, target, found.gradeSchool(), boardPeriod, boardScope)
                : board(tenantId, target, boardPeriod, boardScope, selfId);
        List<ClassLeaderboardEntryResponse> all = forViewer(board, userId);
        List<ClassLeaderboardEntryResponse> visible = all.stream()
                .filter(entry -> viewerOnly ? entry.isViewer() : entry.isViewer() || !board.hidden().contains(entry.studentId())).toList();
        List<ClassLeaderboardEntryResponse> gradeAll = board.scope() == Scope.GRADE ? all
                : forViewer(selfId == null ? cachedBoard(tenantId, target, found.gradeSchool(), board.period(), Scope.GRADE)
                        : board(tenantId, target, board.period(), Scope.GRADE, selfId), userId);
        return board.response(target, true, selfHidden, visible, me(all, gradeAll));
    }

    @Transactional
    public boolean setHidden(String tenantId, String userId, boolean hidden) {
        StudentIdentity student = requireStudent(tenantId, userId);
        evictStudentBoards(tenantId, userId);
        jdbc.update("update lms_students set leaderboard_hidden = :hidden, updated_at = now() where tenant_id = :tenantId and id = :id",
                Map.of("hidden", hidden, "tenantId", tenantId, "id", student.studentId()));
        return hidden;
    }

    @Transactional(readOnly = true)
    public List<LeaderboardClassResponse> classes(Manager manager) {
        if (manager.tenantWide()) return classRows(manager.tenantId(), null);
        List<String> ids = classrooms.findTeacherClassOptions(manager.tenantId(), manager.userId()).stream()
                .map(option -> option.id()).toList();
        return ids.isEmpty() ? List.of() : classRows(manager.tenantId(), ids);
    }

    @Transactional(readOnly = true)
    public ClassLeaderboardResponse forManager(Manager manager, String classId, String period) {
        LeaderboardClassResponse target = requireClass(manager, classId);
        Board board = cachedBoard(manager.tenantId(), target, null, boardPeriod(period), boardScope(null));
        return board.response(target, target.leaderboardEnabled(), false, forViewer(board, manager.userId()), null);
    }

    /** Rank (tier, XP in the division, this week's changes) of every member of a class the manager may see, hidden students included. */
    @Transactional(readOnly = true)
    public List<ClassRankStudentResponse> classRanks(Manager manager, String classId) {
        LeaderboardClassResponse target = requireClass(manager, classId);
        Map<String, String> names = new LinkedHashMap<>();
        byName(jdbc.query(MEMBERS, Map.of("tenantId", manager.tenantId(), "classIds", List.of(target.id()), "selfId", ""), (rs, row) ->
                new Member(rs.getString("id"), rs.getString("full_name"), rs.getString("auth_user_id"), rs.getBoolean("leaderboard_hidden"))))
                .forEach(member -> names.put(member.studentId(), member.fullName()));
        return ranks.classRanks(manager.tenantId(), target.id(), names);
    }

    /** BUG-099: every XP gain, loss and tier move of one member of a class the manager may see. */
    @Transactional(readOnly = true)
    public StudentRankHistoryResponse studentRankHistory(Manager manager, String classId, String studentId) {
        Member member = requireMember(manager, classId, studentId);
        return ranks.history(manager.tenantId(), member.studentId(), member.fullName(), true);
    }

    /** The member of a class the manager may open; {@code studentId} null checks the class only and returns null. */
    Member requireMember(Manager manager, String classId, String studentId) {
        LeaderboardClassResponse target = requireClass(manager, classId);
        if (studentId == null) return null;
        return jdbc.query(MEMBERS, Map.of("tenantId", manager.tenantId(), "classIds", List.of(target.id()), "selfId", ""), (rs, row) ->
                new Member(rs.getString("id"), rs.getString("full_name"), rs.getString("auth_user_id"), rs.getBoolean("leaderboard_hidden")))
                .stream().filter(m -> m.studentId().equals(studentId)).findFirst()
                .orElseThrow(() -> new ForbiddenException("The student is not a member of the class."));
    }

    @Transactional
    public LeaderboardClassResponse setEnabled(Manager manager, String classId, boolean enabled) {
        LeaderboardClassResponse target = requireClass(manager, classId);
        jdbc.update("update academic_classes set leaderboard_enabled = :enabled, updated_at = now() where tenant_id = :tenantId and id = :id",
                Map.of("enabled", enabled, "tenantId", manager.tenantId(), "id", target.id()));
        // A grade board includes or drops this class, so every board of this tenant is stale; other tenants keep theirs.
        evictBoards(manager.tenantId(), board -> true);
        // The (cached) student dashboard tells the student menu whether to show "Thi đua": only this class's members (enrolments too).
        List<String> memberLogins = jdbc.query(ALL_MEMBERS, Map.of("tenantId", manager.tenantId(), "classIds", List.of(target.id())),
                (rs, row) -> rs.getString("auth_user_id")).stream().filter(login -> login != null && !login.isBlank()).toList();
        if (!memberLogins.isEmpty()) caches.evictScopesAfterCommit(manager.tenantId(), Map.of("studentDashboard", memberLogins));
        return new LeaderboardClassResponse(target.id(), target.name(), enabled, target.grade(), target.academicYear(), target.schoolName());
    }

    private Period boardPeriod(String value) {
        try {
            return LeaderboardXp.period(value);
        } catch (IllegalArgumentException invalid) {
            throw new BadRequestException("period must be WEEK, MONTH, TERM or COURSE and scope CLASS or GRADE.");
        }
    }

    private Scope boardScope(String value) {
        try {
            return LeaderboardXp.scope(value);
        } catch (IllegalArgumentException invalid) {
            throw new BadRequestException("period must be WEEK, MONTH, TERM or COURSE and scope CLASS or GRADE.");
        }
    }

    /**
     * The board is the same for every classmate, and a grade board for every class of the school, grade and year: only a class that shows
     * its board gets here with scope GRADE, so {@link #gradeClassIds} gives them all the same classes. {@code gradeSchool} null (a class
     * without school or grade): its grade is itself.
     */
    private Board cachedBoard(String tenantId, LeaderboardClassResponse target, String gradeSchool, Period period, Scope scope) {
        String of = scope == Scope.GRADE && gradeSchool != null ? gradeSchool + '|' + target.grade() + '|' + target.academicYear() : target.id();
        return boards.get(tenantId + '|' + of + '|' + period + '|' + scope, key -> board(tenantId, target, period, scope, ""));
    }

    /** Drops the boards of one tenant that match; a read between the clear and the commit re-caches the old board, so clear again after commit. */
    private void evictBoards(String tenantId, Predicate<Board> which) {
        String prefix = tenantId + '|';
        Runnable evict = () -> boards.asMap().entrySet().removeIf(e -> e.getKey().startsWith(prefix) && which.test(e.getValue()));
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

    /** Only the boards this login appears on (hide toggle, frame pick); the rest of the tenant keeps its boards. */
    void evictStudentBoards(String tenantId, String userId) {
        evictBoards(tenantId, board -> board.viewerIndex().containsKey(userId));
        ranks.evictBoards(tenantId);
    }

    void clearBoardCache() {
        boards.invalidateAll();
        ranks.keepBoards(true);
    }

    /** {@code selfId}: the test student viewing its own board, or "" for the board everyone else shares. */
    private Board board(String tenantId, LeaderboardClassResponse target, Period period, Scope scope, String selfId) {
        List<String> classIds = scope == Scope.GRADE ? gradeClassIds(tenantId, target.id()) : List.of(target.id());
        List<Member> members = jdbc.query(MEMBERS, Map.of("tenantId", tenantId, "classIds", classIds, "selfId", selfId), (rs, row) ->
                new Member(rs.getString("id"), rs.getString("full_name"), rs.getString("auth_user_id"), rs.getBoolean("leaderboard_hidden")));
        Window current = LeaderboardXp.window(period, ZonedDateTime.now(LeaderboardXp.ZONE));
        boolean course = period == Period.COURSE;
        // The course board has no "previous period" column: its rank change is only measured against yesterday.
        Window previous = course ? null : current.previous(period);
        Set<String> hidden = new HashSet<>();
        Map<String, String> loginOf = new HashMap<>();
        members.forEach(member -> {
            if (member.hidden()) hidden.add(member.studentId());
            if (member.authUserId() != null) loginOf.put(member.studentId(), member.authUserId());
        });
        Map<String, Integer> xp = new HashMap<>();
        Map<String, Integer> yesterdayXp = new HashMap<>();
        Map<String, Integer> todayXp = new HashMap<>();
        Map<String, Integer> previousXp = new HashMap<>();
        Map<String, Integer> streaks = new HashMap<>();
        Map<String, Integer> submitted = new HashMap<>();
        if (!members.isEmpty()) {
            List<String> ids = members.stream().map(Member::studentId).toList();
            LocalDate today = LocalDate.now(LeaderboardXp.ZONE);
            ZonedDateTime todayStart = today.atStartOfDay(LeaderboardXp.ZONE);
            // The PET's streak, the one the student's sidebar shows (#279).
            streaks.putAll(pets.streaks(tenantId, ids));
            ZonedDateTime since = course ? current.start() : previous.start();
            Map<String, Object> params = Map.of("tenantId", tenantId, "studentIds", ids, "states", LmsStatePolicy.completedAttemptStates(),
                    "since", since.toOffsetDateTime());
            jdbc.query(HAND_INS, params, rs -> {
                if (!rs.getObject("submitted_at", java.time.OffsetDateTime.class).toInstant().isBefore(current.start().toInstant())) {
                    submitted.merge(rs.getString("student_id"), 1, Integer::sum);
                }
            });
            // XP is the rank ledger's (same formula, penalties included); no streak multiplier, it would count twice.
            Map<String, Object> xpParams = new HashMap<>(params);
            xpParams.put("start", current.start().toOffsetDateTime());
            xpParams.put("today", todayStart.toOffsetDateTime());
            xpParams.put("previousEnd", (previous == null ? since : previous.end()).toOffsetDateTime());
            jdbc.query(LEDGER_XP, xpParams, rs -> {
                String studentId = rs.getString("student_id");
                sum(rs, "xp", studentId, xp);
                sum(rs, "before_today", studentId, yesterdayXp);
                sum(rs, "today", studentId, todayXp);
                sum(rs, "previous", studentId, previousXp);
            });
            // A period's penalties can outweigh its gains; the board shows 0, not negative XP.
            xp.replaceAll((studentId, value) -> Math.max(0, value));
            yesterdayXp.replaceAll((studentId, value) -> Math.max(0, value));
            previousXp.replaceAll((studentId, value) -> Math.max(0, value));
        }
        Map<String, Tier> memberTiers = tiers.tiersFor(tenantId, members.stream().map(Member::studentId).toList());
        List<ClassLeaderboardEntryResponse> ranked = course
                ? rank(members, xp, standings(memberTiers), Map.of(), standingsToday(tenantId, members), todayXp, streaks, submitted, memberTiers)
                : rank(members, xp, xp, previousXp, yesterdayXp, todayXp, streaks, submitted, memberTiers);
        Map<String, Integer> viewerIndex = new HashMap<>();
        for (int i = 0; i < ranked.size(); i++) {
            String login = loginOf.get(ranked.get(i).studentId());
            if (login != null) viewerIndex.putIfAbsent(login, i);
        }
        return new Board(period, scope, current, hidden, ranked, viewerIndex, memberTiers);
    }

    private static void sum(java.sql.ResultSet rs, String column, String studentId, Map<String, Integer> into) throws java.sql.SQLException {
        int value = rs.getInt(column);
        if (!rs.wasNull()) into.put(studentId, value);
    }

    /** Same grade, school and year as the class; classes whose teacher switched the board off stay out. */
    private List<String> gradeClassIds(String tenantId, String classId) {
        List<String> ids = jdbc.queryForList("""
                select peer.id from academic_classes peer
                join academic_classes own on own.tenant_id = peer.tenant_id and own.id = :classId
                where peer.tenant_id = :tenantId and peer.school_id = own.school_id and peer.grade = own.grade
                  and peer.academic_year is not distinct from own.academic_year
                  and (peer.leaderboard_enabled or peer.id = own.id)
                """, Map.of("tenantId", tenantId, "classId", classId), String.class);
        return ids.isEmpty() ? List.of(classId) : ids;
    }

    /** The school-year board follows the rank, not the XP sum: a demotion or a lost series moves the rank without moving the sum alike. */
    private static Map<String, Integer> standings(Map<String, Tier> tiers) {
        Map<String, Integer> result = new HashMap<>();
        tiers.forEach((id, tier) -> result.put(id, RankSeats.standing(tier.tierKey(), tier.division(), tier.lp())));
        return result;
    }

    /** Standings at the start of today, for the change since yesterday. */
    private Map<String, Integer> standingsToday(String tenantId, List<Member> members) {
        Map<String, Integer> result = new HashMap<>();
        if (members.isEmpty()) return result;
        jdbc.query(STANDING_BEFORE, Map.of("tenantId", tenantId, "studentIds", members.stream().map(Member::studentId).toList(),
                "season", tiers.seasonKey(tenantId), "before", LocalDate.now(LeaderboardXp.ZONE).atStartOfDay(LeaderboardXp.ZONE).toOffsetDateTime()),
                rs -> { result.put(rs.getString("student_id"), RankSeats.standing(rs.getString("tier_key"),
                        (Integer) rs.getObject("division"), rs.getInt("lp_after"))); });
        return result;
    }

    /** The whole board ranked once at build time (viewer flag off, tiers of hidden students withheld); per viewer see {@link #forViewer}.
     * Ordered by {@code scoreOf}. */
    static List<ClassLeaderboardEntryResponse> rank(List<Member> members, Map<String, Integer> xpOf, Map<String, Integer> scoreOf,
                                                            Map<String, Integer> previousScore, Map<String, Integer> yesterdayScore,
                                                            Map<String, Integer> todayXp, Map<String, Integer> streaks,
                                                            Map<String, Integer> submitted, Map<String, Tier> tierOf) {
        List<Member> byName = byName(members);
        Map<String, Integer> previousRanks = ranks(byName, previousScore);
        Map<String, Integer> yesterdayRanks = ranks(byName, yesterdayScore);
        List<Member> order = ordered(byName, scoreOf);
        List<ClassLeaderboardEntryResponse> entries = new ArrayList<>(order.size());
        for (int i = 0; i < order.size(); i++) {
            Member member = order.get(i);
            int xp = xpOf.getOrDefault(member.studentId(), 0);
            int score = scoreOf.getOrDefault(member.studentId(), 0);
            Integer rank = score > 0 ? i + 1 : null;
            Integer before = previousRanks.get(member.studentId());
            Integer yesterday = yesterdayRanks.get(member.studentId());
            // A student who hid themselves shows no tier or frame to others (spec 5.7).
            Tier tier = member.hidden() ? null : tierOf.get(member.studentId());
            entries.add(new ClassLeaderboardEntryResponse(rank, member.studentId(), member.fullName(), xp,
                    streaks.getOrDefault(member.studentId(), 0),
                    rank != null && before != null ? before - rank : null, false,
                    rank != null && yesterday != null ? yesterday - rank : null,
                    submitted.getOrDefault(member.studentId(), 0),
                    Math.max(0, todayXp.getOrDefault(member.studentId(), 0)),
                    tier == null ? null : tier.tierKey(), tier == null ? null : tier.division(),
                    tier == null ? null : tier.frameKey(), member.hidden(), tier != null && tier.challenger(),
                    tier != null && tier.grandmaster(), lpOf(tier), score));
        }
        return entries;
    }

    /** The board's entries as one viewer sees them: their own row is flagged and keeps its tier even when they hide. */
    static List<ClassLeaderboardEntryResponse> forViewer(Board board, String viewerUserId) {
        Integer index = viewerUserId == null ? null : board.viewerIndex().get(viewerUserId);
        if (index == null) return board.ranked();
        ClassLeaderboardEntryResponse own = board.ranked().get(index);
        Tier tier = board.tiers().get(own.studentId());
        List<ClassLeaderboardEntryResponse> entries = new ArrayList<>(board.ranked());
        entries.set(index, new ClassLeaderboardEntryResponse(own.rank(), own.studentId(), own.studentName(), own.xp(),
                own.streakDays(), own.rankChange(), true, own.rankDelta(), own.submittedInPeriod(), own.xpToday(),
                tier == null ? null : tier.tierKey(), tier == null ? null : tier.division(),
                tier == null ? null : tier.frameKey(), own.hidden(), tier != null && tier.challenger(),
                tier != null && tier.grandmaster(), lpOf(tier), own.standing()));
        return entries;
    }

    /** XP in the division; null without a tier (a worn frame alone is no rank). */
    private static Integer lpOf(Tier tier) {
        return tier == null || tier.tierKey() == null ? null : tier.lp();
    }

    private static Map<String, Integer> ranks(List<Member> byName, Map<String, Integer> xp) {
        Map<String, Integer> ranks = new HashMap<>();
        List<Member> order = ordered(byName, xp);
        for (int i = 0; i < order.size() && xp.getOrDefault(order.get(i).studentId(), 0) > 0; i++) {
            ranks.put(order.get(i).studentId(), i + 1);
        }
        return ranks;
    }

    /** The viewer's standing; {@code grade} is the whole-grade board of the same period (the same board for scope GRADE). */
    static LeaderboardMeResponse me(List<ClassLeaderboardEntryResponse> entries, List<ClassLeaderboardEntryResponse> gradeEntries) {
        ClassLeaderboardEntryResponse mine = entries.stream().filter(ClassLeaderboardEntryResponse::isViewer).findFirst().orElse(null);
        ClassLeaderboardEntryResponse gradeMine = gradeEntries.stream().filter(ClassLeaderboardEntryResponse::isViewer).findFirst().orElse(null);
        if (mine == null) return new LeaderboardMeResponse(null, entries.size(), 0, null, gradeEntries.size(), null, null);
        Integer toNext = null;
        String nextName = null;
        if (mine.rank() != null && mine.rank() > 1) {
            ClassLeaderboardEntryResponse above = entries.get(mine.rank() - 2);
            toNext = above.standing() - mine.standing() + 1; // strictly more XP passes; ties are broken by name
            nextName = "Hạng " + (mine.rank() - 1);
        }
        return new LeaderboardMeResponse(mine.rank(), entries.size(), mine.xp(), gradeMine == null ? null : gradeMine.rank(),
                gradeEntries.size(), toNext, nextName);
    }

    /** Name order (Vietnamese collation, then id), computed once per board; the XP orders are stable sorts over it. */
    private static List<Member> byName(List<Member> members) {
        Collator collator = (Collator) VI_COLLATOR.clone(); // Collator is not thread-safe
        return members.stream().sorted(Comparator.comparing((Member member) -> member.fullName() == null ? "" : member.fullName(), collator)
                .thenComparing(Member::studentId)).toList();
    }

    private static List<Member> ordered(List<Member> byName, Map<String, Integer> xp) {
        return byName.stream().sorted(Comparator.comparingInt((Member member) -> -xp.getOrDefault(member.studentId(), 0))).toList();
    }

    private StudentIdentity requireStudent(String tenantId, String userId) {
        StudentIdentity student = identities.byAuthUser(tenantId, userId);
        if (!student.exists()) throw new ResourceNotFoundException("Authenticated student was not found.");
        return student;
    }

    private LeaderboardClassResponse requireClass(Manager manager, String classId) {
        if (classId == null || classId.isBlank()) throw new BadRequestException("classId is required.");
        String id = classId.trim();
        if (!manager.tenantWide() && classrooms.findTeacherClassOptions(manager.tenantId(), manager.userId()).stream()
                .noneMatch(option -> id.equals(option.id()))) {
            throw new ForbiddenException("The class is outside the leaderboard manager scope.");
        }
        return classRows(manager.tenantId(), List.of(id)).stream().findFirst()
                .orElseThrow(() -> new ForbiddenException("The class is outside the leaderboard manager scope."));
    }

    /** {@code ids == null}: every class of the tenant. */
    private List<LeaderboardClassResponse> classRows(String tenantId, List<String> ids) {
        String sql = CLASS_ROWS + (ids == null ? "" : " and c.id in (:ids)") + " order by c.name, c.id";
        Map<String, Object> params = ids == null ? Map.of("tenantId", tenantId) : Map.of("tenantId", tenantId, "ids", ids);
        return jdbc.query(sql, params, (rs, row) ->
                new LeaderboardClassResponse(rs.getString("id"), rs.getString("name"), rs.getBoolean("leaderboard_enabled"),
                        rs.getString("grade"), rs.getString("academic_year"), rs.getString("school_name")));
    }

    public record Manager(String tenantId, String userId, boolean tenantWide) { }

    /** Tier shown next to a student (null fields when untiered or no frame is worn). */
    record Tier(String tierKey, Integer division, int lp, String frameKey, boolean challenger, boolean grandmaster) { }

    record Member(String studentId, String fullName, String authUserId, boolean hidden) { }

    /** {@code viewerIndex}: login to the position of that member in {@code ranked}; {@code tiers} keeps every tier for the viewer's own row. */
    record Board(Period period, Scope scope, Window window, Set<String> hidden,
                         List<ClassLeaderboardEntryResponse> ranked, Map<String, Integer> viewerIndex, Map<String, Tier> tiers) {
        ClassLeaderboardResponse response(LeaderboardClassResponse target, boolean enabled, boolean viewerHidden, List<ClassLeaderboardEntryResponse> entries,
                                          LeaderboardMeResponse me) {
            return new ClassLeaderboardResponse(target.id(), target.name(), enabled, period.name(), scope.name(),
                    window.end().toOffsetDateTime().toString(), viewerHidden, entries, me);
        }
    }
}
