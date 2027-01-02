package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentWalletResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.WalletEventResponse;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.WalletEngine.EggOffer;
import com.erg.ergspringboot.elearning.internal.engagement.WalletEngine.Item;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The student's coins and gems (V234, {@link WalletEngine}). Like the rank and PET ledgers the wallet ledger is final: a read
 * appends the hand-ins not written yet (none when {@link StudentFactStamps} saw no change),
 * from the rank's own facts ({@link RankFacts#FACTS} for first hand-ins,
 * {@link RankFacts#REDOS} for improving redos, {@link RankFacts#WALLET_PRACTICES} for self-study), so coins never
 * disagree with the rank. Buying locks the wallet row.
 */
@Service
public class StudentWalletService {

    static final int RECENT = 20;
    static final int HISTORY = 3000;

    private static final String ROW = "from student_wallet where tenant_id = :t and student_id = :s";

    private final LmsStudentIdentityLookup identities;
    private final StudentPetService pets;
    private final RankSeasons seasons;
    private final NamedParameterJdbcTemplate jdbc;
    private final StudentFactStamps stamps;
    // Coins count from the rank start (owner 13/12/2026: backfill the school year; was 12/12/2026).
    private Instant coinStart = RankEngine.RANK_START;

    public StudentWalletService(LmsStudentIdentityLookup identities, StudentPetService pets, RankSeasons seasons, JdbcTemplate jdbc,
                                Clock clock) {
        this.identities = identities;
        this.pets = pets;
        this.seasons = seasons;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.stamps = new StudentFactStamps(this.jdbc, clock);
    }

    /** Tests only. */
    void coinStart(Instant start) {
        this.coinStart = start;
    }

    /** best: what a retry is compared with (the assignment, or quiz|part of a self-study); retry: a REDO or a self-study retry. */
    record Earned(String kind, String assignmentId, String best, String attemptId, Instant at, int correct, double score10,
                          boolean late, boolean rushed, boolean retry, boolean noAnswers, boolean wasRushed) { }

    /** The viewer's wallet, brought up to date first. */
    @Transactional
    public StudentWalletResponse myWallet(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        refresh(tenantId, studentId);
        return read(tenantId, studentId);
    }

    /** The viewer's whole wallet history, newest first; the refund rows carry the hand-in's own time. */
    @Transactional
    public List<WalletEventResponse> myWalletHistory(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        refresh(tenantId, studentId);
        return events(tenantId, studentId, HISTORY);
    }

    /** The job's hook: one student's wallet brought up to date without them opening it, so teachers see the real balance. */
    @Transactional
    public void sync(String tenantId, String studentId) {
        Season season = Season.at(Instant.now());
        String stamp = stamps.now(tenantId, studentId, season.key());
        // The rank recompute before it has just brought the PET up to date. Only here: a purchase needs the PET row locked first.
        pets.refresh(tenantId, studentId, season);
        appendWallet(tenantId, studentId, season, stamp);
    }

    /** {@link #append} for a read: skipped, without the row locks, while the student has nothing new since the last one. */
    private void refresh(String tenantId, String studentId) {
        Season season = Season.at(Instant.now());
        if (!stamps.upToDate(tenantId, studentId, stamps.now(tenantId, studentId, season.key()))) append(tenantId, studentId);
    }

    /** Every student of the tenant (self-study-only students included, whom the rank facts miss). */
    List<String> studentsOf(String tenantId) {
        return jdbc.queryForList("select id from lms_students where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), String.class);
    }

    /** A wearable (WalletEngine.ITEMS, once) or the food (+fullness on the hatched PET, now). */
    @Transactional
    public StudentWalletResponse buy(String tenantId, String userId, String item) {
        String studentId = requireStudent(tenantId, userId);
        seasons.requirePetOpen(tenantId);
        append(tenantId, studentId);
        MapSqlParameterSource key = key(tenantId, studentId);
        boolean food = WalletEngine.FOOD.equals(item);
        Item wear = item == null ? null : WalletEngine.ITEMS.get(item);
        if (!food && wear == null) throw new BadRequestException("Unknown shop item.");
        int coins = food ? WalletEngine.FOOD_COINS : wear.coins();
        int gems = food ? 0 : wear.gems();
        requireFunds(key, coins, gems);
        if (food) {
            int fed = jdbc.update("""
                    update student_pet set fullness = least(100, fullness + :add), fed_at = now(), hungry_days = 0, updated_at = now()
                    where tenant_id = :t and student_id = :s and hatched_at is not null and fullness < 100
                    """, new MapSqlParameterSource(key.getValues()).addValue("add", PetEngine.FEED_FULLNESS));
            if (fed == 0) throw new ConflictException("The PET is not hatched yet or is full.");
        } else {
            int added = jdbc.update("insert into student_pet_item (tenant_id, student_id, item) values (:t, :s, :item) on conflict do nothing",
                    new MapSqlParameterSource(key.getValues()).addValue("item", item));
            if (added == 0) throw new ConflictException("The item is already owned.");
        }
        spend(key, item, coins, gems);
        return read(tenantId, studentId);
    }

    /** An egg (WalletEngine.EGGS) into a free egg slot; a full shelf or a short wallet takes nothing. */
    @Transactional
    public PetEggResponse buyEgg(String tenantId, String userId, String offer) {
        String studentId = requireStudent(tenantId, userId);
        EggOffer egg = offer == null ? null : WalletEngine.EGGS.get(offer);
        if (egg == null) throw new BadRequestException("Unknown shop item.");
        append(tenantId, studentId);
        MapSqlParameterSource key = key(tenantId, studentId);
        requireFunds(key, egg.coins(), egg.gems());
        PetEggResponse bought = pets.addEgg(tenantId, studentId, WalletEngine.TET_EGG.equals(offer), egg.rarity());
        spend(key, offer, egg.coins(), egg.gems());
        return bought;
    }

    /** append() holds the wallet row's lock, so the balance stays until {@link #spend}. */
    private void requireFunds(MapSqlParameterSource key, int coins, int gems) {
        if (jdbc.queryForList("select 1 " + ROW + " and coins >= :coins and gems >= :gems",
                new MapSqlParameterSource(key.getValues()).addValue("coins", coins).addValue("gems", gems)).isEmpty()) {
            throw new ConflictException("Not enough coins or gems.");
        }
    }

    private void spend(MapSqlParameterSource key, String item, int coins, int gems) {
        jdbc.update("update student_wallet set coins = coins - :coins, gems = gems - :gems, updated_at = now() where tenant_id = :t and student_id = :s",
                new MapSqlParameterSource(key.getValues()).addValue("coins", coins).addValue("gems", gems));
        Instant now = Instant.now();
        jdbc.update("""
                insert into student_wallet_ledger (id, tenant_id, student_id, kind, item, coins_delta, gems_delta, day, at)
                values (:id, :t, :s, 'BUY', :item, :coins, :gems, :day, cast(:at as timestamptz))
                """, new MapSqlParameterSource(key.getValues()).addValue("id", UUID.randomUUID().toString()).addValue("item", item)
                .addValue("coins", -coins).addValue("gems", -gems).addValue("day", PetEngine.day(now)).addValue("at", offset(now)));
    }

    /** The whole outfit: owned items, at most one per slot; an empty list undresses. */
    @Transactional
    public StudentWalletResponse wear(String tenantId, String userId, List<String> items) {
        String studentId = requireStudent(tenantId, userId);
        seasons.requirePetOpen(tenantId);
        MapSqlParameterSource key = key(tenantId, studentId);
        List<String> wanted = items == null ? List.of() : items.stream().distinct().toList();
        Set<String> owned = new HashSet<>(jdbc.queryForList("select item from student_pet_item where tenant_id = :t and student_id = :s", key,
                String.class));
        Set<String> slots = new HashSet<>();
        for (String item : wanted) {
            Item wear = WalletEngine.ITEMS.get(item);
            if (wear == null || !owned.contains(item)) throw new BadRequestException("The item is not owned.");
            if (!slots.add(wear.slot())) throw new BadRequestException("Only one item per slot.");
        }
        jdbc.update("""
                insert into student_wallet (tenant_id, student_id, worn) values (:t, :s, :worn)
                on conflict (tenant_id, student_id) do update set worn = excluded.worn, updated_at = now()
                """, new MapSqlParameterSource(key.getValues()).addValue("worn", String.join(",", wanted)));
        return read(tenantId, studentId);
    }

    /** Appends the season's hand-ins, self-study and streak rewards not in the ledger yet; serialized by the row lock. */
    void append(String tenantId, String studentId) {
        Season season = Season.at(Instant.now());
        String stamp = stamps.now(tenantId, studentId, season.key());
        pets.append(tenantId, studentId, season);
        appendWallet(tenantId, studentId, season, stamp);
    }

    private void appendWallet(String tenantId, String studentId, Season season, String stamp) {
        stamps.written(tenantId, studentId, stamp);
        MapSqlParameterSource key = key(tenantId, studentId);
        jdbc.update("insert into student_wallet (tenant_id, student_id) values (:t, :s) on conflict do nothing", key);
        jdbc.query("select 1 " + ROW + " for update", key, ResultSet::next);

        Instant from = season.countedFrom().toInstant().isAfter(coinStart) ? season.countedFrom().toInstant() : coinStart;
        Map<String, Integer> written = new HashMap<>();
        Map<String, Integer> writtenCorrect = new HashMap<>();
        Map<String, Integer> best = new HashMap<>();
        Map<LocalDate, Integer> perDay = new HashMap<>();
        jdbc.query("""
                select id, kind, assignment_id, correct, coins_delta, day, at from student_wallet_ledger
                where tenant_id = :t and student_id = :s and kind in ('EARN', 'REDO', 'PRACTICE', 'PRACFIX', 'STREAK')
                """, key, rs -> {
            written.merge(rs.getString("id"), rs.getInt("coins_delta"), Integer::sum);
            writtenCorrect.put(rs.getString("id"), rs.getInt("correct"));
            String kind = rs.getString("kind");
            if ("STREAK".equals(kind)) return;
            perDay.merge(rs.getObject("day", LocalDate.class), rs.getInt("coins_delta"), Integer::sum);
            // Rows from `from` on come back as events in time order (so a backfill sees the right baseline); older rows seed it.
            // shortcut: a self-study retry of a part first done before `from` has no baseline and earns nothing.
            if (!"PRACTICE".equals(kind) && !"PRACFIX".equals(kind) && instant(rs, "at").isBefore(from)) {
                best.merge(rs.getString("assignment_id"), rs.getInt("correct"), Math::max);
            }
        });

        MapSqlParameterSource params = StudentRankService.factParams(tenantId, studentId, OffsetDateTime.ofInstant(from, LeaderboardXp.ZONE),
                season.end().toOffsetDateTime());
        List<Earned> events = new ArrayList<>(jdbc.query(RankFacts.of(RankFacts.FACTS, studentId), params, (rs, n) -> earned(rs, null)));
        events.addAll(jdbc.query(RankFacts.of(RankFacts.REDOS, studentId), params,
                (rs, n) -> rs.getBoolean("improved") ? earned(rs, rs.getString("attempt_id")) : null));
        events.addAll(jdbc.query(RankFacts.of(RankFacts.WALLET_PRACTICES, studentId), params, (rs, n) -> rs.getBoolean("better") ? practice(rs) : null));
        events.removeIf(e -> e == null || e.at().isBefore(from));
        events.sort(Comparator.comparing(Earned::at).thenComparing(Earned::kind));
        List<String> assignmentIds = events.stream().map(Earned::assignmentId).filter(Objects::nonNull).distinct().toList();
        // Not Set.of(): self-study events have no assignment, and Set.of().contains(null) throws.
        Set<String> withDue = assignmentIds.isEmpty() ? new HashSet<>() : new HashSet<>(jdbc.queryForList(
                "select id from lms_assignments where tenant_id = :t and due_at is not null and id in (:ids)",
                new MapSqlParameterSource("t", tenantId).addValue("ids", assignmentIds), String.class));

        int coins = 0;
        int gems = 0;
        for (Earned e : events) {
            String id = StudentRankService.id(tenantId, studentId, "wallet", e.kind(), e.assignmentId(), e.attemptId());
            Integer before = best.get(e.best());
            best.merge(e.best(), e.correct(), Math::max);
            Integer old = written.get(id);
            if (old != null && !e.retry()) {
                // A self-study first run written with fewer correct answers (the 0 of a run without answer rows): topped up once, adding only.
                // Owner 22/12/2026 (#304): coins a hand-in lost to the old, wider rushed rule, paid once.
                if (e.wasRushed() && old == 0 && practiceTopUp(e, old, writtenCorrect.getOrDefault(id, Integer.MAX_VALUE)) == 0) {
                    String refund = StudentRankService.id(tenantId, studentId, "wallet", "RUSHFIX", e.assignmentId(), e.attemptId());
                    LocalDate rushedDay = PetEngine.day(e.at());
                    int owed = written.containsKey(refund) ? 0 : WalletEngine.capped(WalletEngine.first(e.correct(), e.score10(),
                            withDue.contains(e.assignmentId()) && !e.late(), false), perDay.getOrDefault(rushedDay, 0));
                    if (owed <= 0) continue;
                    perDay.merge(rushedDay, owed, Integer::sum);
                    coins += owed;
                    insert(key, refund, e.kind(), e.assignmentId(), e.attemptId(), e.correct(), owed, 0, rushedDay, e.at());
                    continue;
                }
                if (!"PRACTICE".equals(e.kind())) continue;
                String fix = StudentRankService.id(tenantId, studentId, "wallet", "PRACFIX", e.assignmentId(), e.attemptId());
                int raw = practiceTopUp(e, old, writtenCorrect.getOrDefault(id, Integer.MAX_VALUE));
                if (written.containsKey(fix) || raw <= 0) continue;
                LocalDate fixDay = PetEngine.day(e.at());
                int delta = WalletEngine.capped(raw, perDay.getOrDefault(fixDay, 0));
                perDay.merge(fixDay, delta, Integer::sum);
                coins += delta;
                insert(key, fix, "PRACFIX", e.assignmentId(), e.attemptId(), e.correct(), delta, 0, fixDay, e.at());
                continue;
            }
            // A retry whose first try is outside the season has no baseline and earns nothing.
            if (e.retry() && before == null) continue;
            LocalDate day = PetEngine.day(e.at());
            boolean beforeDue = withDue.contains(e.assignmentId()) && !e.late();
            int raw = e.retry() ? WalletEngine.redo(e.correct(), before, e.score10(), beforeDue, e.rushed())
                    : WalletEngine.first(e.correct(), e.score10(), beforeDue, e.rushed());
            if (old != null) {
                // Owner 15/12/2026: a retry written under the old per-answer rule gets the rest of its 90% as one top-up row.
                id = StudentRankService.id(tenantId, studentId, "wallet", "REDO90", e.assignmentId(), e.attemptId());
                if (written.containsKey(id) || raw <= old) continue;
                raw -= old;
            }
            int delta = WalletEngine.capped(raw, perDay.getOrDefault(day, 0));
            perDay.merge(day, delta, Integer::sum);
            coins += delta;
            insert(key, id, e.kind(), e.assignmentId(), e.attemptId(), e.correct(), delta, 0, day, e.at());
        }
        // Streak rewards ride on the PET ledger's STREAK rows (one per day the streak grows).
        List<Object[]> streaks = jdbc.query("""
                select id, streak, at from student_pet_ledger
                where tenant_id = :t and student_id = :s and kind = 'STREAK' and (streak in (:lengths) or streak % 7 = 0) and at >= cast(:from as timestamptz)
                """, new MapSqlParameterSource(key.getValues()).addValue("from", offset(from))
                .addValue("lengths", lengths()), (rs, n) -> new Object[] {rs.getString("id"), rs.getInt("streak"), instant(rs, "at")});
        for (Object[] row : streaks) {
            String id = StudentRankService.id(tenantId, studentId, "wallet", "STREAK", (String) row[0]);
            Instant at = (Instant) row[2];
            if (written.containsKey(id) || at.isBefore(WalletEngine.STREAK_COINS_FROM) && WalletEngine.streakGems((Integer) row[1]) == 0) continue;
            int addCoins = WalletEngine.STREAK_COINS.getOrDefault((Integer) row[1], 0);
            int addGems = WalletEngine.streakGems((Integer) row[1]);
            coins += addCoins;
            gems += addGems;
            insert(key, id, "STREAK", null, null, (Integer) row[1], addCoins, addGems, PetEngine.day(at), at);
        }
        // A gem for the top player of a match of Phố Tri Thức (#289): two or more players, a right answer, and only the
        // class's first GAME_GEMS_A_CLASS_WEEK such matches of the week. GAME rows carry the room in assignment_id.
        Set<String> paidRooms = new HashSet<>(jdbc.queryForList(
                "select assignment_id from student_wallet_ledger where tenant_id = :t and student_id = :s and kind = 'GAME'", key, String.class));
        String won = """
                from game_room %1$s join game_player %1$sp on %1$sp.room_id = %1$s.id and %1$sp.rank = 1 and %1$sp.correct_count > 0
                where %1$s.tenant_id = :t and %1$s.game_type = 'TOWN' and %1$s.status = 'ENDED'
                  and (select count(*) from game_player o where o.room_id = %1$s.id) > 1
                """;
        String week = "date_trunc('week', %s.ended_at at time zone 'Asia/Ho_Chi_Minh')";
        List<Object[]> wins = jdbc.query("select r.id, r.ended_at " + won.formatted("r") + """
                  and r.ended_at >= cast(:from as timestamptz)
                  and rp.user_id = (select auth_user_id from lms_students where tenant_id = :t and id = :s)
                  and (select count(*) %s and e.class_id = r.class_id and e.ended_at < r.ended_at and %s = %s) < :cap
                order by r.ended_at
                """.formatted(won.formatted("e"), week.formatted("e"), week.formatted("r")),
                new MapSqlParameterSource(key.getValues()).addValue("from", offset(from)).addValue("cap", WalletEngine.GAME_GEMS_A_CLASS_WEEK),
                (rs, n) -> new Object[] {rs.getString("id"), instant(rs, "ended_at")});
        for (Object[] win : wins) {
            if (paidRooms.contains((String) win[0])) continue;
            gems++;
            insert(key, StudentRankService.id(tenantId, studentId, "wallet", "GAME", (String) win[0]), "GAME", (String) win[0], null, 0, 0, 1,
                    PetEngine.day((Instant) win[1]), (Instant) win[1]);
        }
        if (coins != 0 || gems != 0) {
            jdbc.update("update student_wallet set coins = coins + :coins, gems = gems + :gems, updated_at = now() where tenant_id = :t and student_id = :s",
                    new MapSqlParameterSource(key.getValues()).addValue("coins", coins).addValue("gems", gems));
        }
    }

    private static List<Integer> lengths() {
        return List.copyOf(WalletEngine.STREAK_COINS.keySet());
    }

    /** correct: on STREAK rows the streak length. */
    private void insert(MapSqlParameterSource key, String id, String kind, String assignmentId, String attemptId, int correct, int coins,
            int gems, LocalDate day, Instant at) {
        jdbc.update("""
                insert into student_wallet_ledger (id, tenant_id, student_id, kind, assignment_id, attempt_id, correct, coins_delta, gems_delta, day, at)
                values (:id, :t, :s, :kind, :assignment, :attempt, :correct, :coins, :gems, :day, cast(:at as timestamptz))
                """, new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("kind", kind).addValue("assignment", assignmentId)
                .addValue("attempt", attemptId).addValue("correct", correct).addValue("coins", coins).addValue("gems", gems)
                .addValue("day", day).addValue("at", offset(at)));
    }

    /** Coins still owed on a self-study first run written with {@code writtenCorrect} answers and {@code old} coins; 0 when nothing is owed. */
    static int practiceTopUp(Earned e, int old, int writtenCorrect) {
        return !e.noAnswers() || e.correct() <= writtenCorrect ? 0 : Math.max(0, WalletEngine.first(e.correct(), e.score10(), false, e.rushed()) - old);
    }

    /** A SUBMIT (attemptId null) or REDO row of the rank's facts; MISSED rows give null. */
    private static Earned earned(ResultSet rs, String attemptId) throws SQLException {
        if ("MISSED".equals(rs.getString("kind"))) return null;
        Instant at = instant(rs, "at");
        Instant startedAt = instant(rs, "started_at");
        Number limit = (Number) rs.getObject("max_duration_minutes");
        Number questions = (Number) rs.getObject("total_questions");
        Integer total = questions == null ? null : questions.intValue();
        Object score = rs.getObject("score");
        Object max = rs.getObject("max_score");
        Object percent = rs.getObject("percent");
        double score10 = StudentRankService.score10(score == null ? null : ((Number) score).doubleValue(),
                max == null ? null : ((Number) max).doubleValue(), percent == null ? null : ((Number) percent).doubleValue());
        int correct = StudentRankService.correct(rs, score10);
        boolean rushed = rushed(startedAt, at, total, score10);
        boolean wasRushed = !rushed && score10 < 8 && RankEngine.rushedTime(startedAt, at, limit == null ? null : limit.intValue(), total);
        String assignmentId = rs.getString("assignment_id");
        return new Earned(attemptId == null ? "EARN" : "REDO", assignmentId, assignmentId, attemptId, at, correct, score10,
                rs.getBoolean("late"), rushed, attemptId != null, false, wasRushed);
    }

    /** The rank's rushed rule of v4 for every hand-in, old ones too: the coins they lost to the wider rule are topped up. */
    private static boolean rushed(Instant startedAt, Instant at, Integer total, double score10) {
        return score10 < RankEngine.RUSHED_BELOW && startedAt != null && RankEngine.tooFast(java.time.Duration.between(startedAt, at), total);
    }

    /** A self-study hand-in (PRACTICES rows carry the attempt id in assignment_id): a first hand-in without the early bonus. */
    private static Earned practice(ResultSet rs) throws SQLException {
        Instant at = instant(rs, "at");
        int questions = rs.getInt("total_questions");
        int total = questions > 0 ? questions : (int) rs.getLong("answer_count");
        int correct = StudentPetService.practiceCorrect(rs);
        double score10 = total > 0 ? Math.min(10, 10.0 * correct / total) : 0;
        Instant startedAt = instant(rs, "started_at");
        boolean rushed = rushed(startedAt, at, total, score10);
        boolean wasRushed = !rushed && score10 < 8 && RankEngine.rushedTime(startedAt, at, null, total);
        return new Earned("PRACTICE", null, rs.getString("quiz_id") + "|" + rs.getInt("part"), rs.getString("assignment_id"), at,
                correct, score10, false, rushed, rs.getBoolean("retry"), rs.getLong("answer_count") == 0, wasRushed);
    }

    private StudentWalletResponse read(String tenantId, String studentId) {
        MapSqlParameterSource key = key(tenantId, studentId);
        Object[] wallet = jdbc.query("select coins, gems, worn " + ROW, key,
                rs -> rs.next() ? new Object[] {rs.getInt(1), rs.getInt(2), rs.getString(3)} : new Object[] {0, 0, null});
        Integer today = jdbc.queryForObject("""
                select coalesce(sum(coins_delta), 0) from student_wallet_ledger
                where tenant_id = :t and student_id = :s and kind in ('EARN', 'REDO', 'PRACTICE', 'PRACFIX') and day = :day
                """, new MapSqlParameterSource(key.getValues()).addValue("day", LocalDate.now(LeaderboardXp.ZONE)), Integer.class);
        List<String> owned = jdbc.queryForList("select item from student_pet_item where tenant_id = :t and student_id = :s order by bought_at, item",
                key, String.class);
        return new StudentWalletResponse((Integer) wallet[0], (Integer) wallet[1], today == null ? 0 : today, WalletEngine.DAILY_CAP, owned,
                worn((String) wallet[2]), events(tenantId, studentId, RECENT));
    }

    /** day_coins: the day's hand-in coins up to this row; best_before: the most correct answers of an earlier run of the same work. */
    private List<WalletEventResponse> events(String tenantId, String studentId, int limit) {
        return jdbc.query("""
                select l.id, l.kind, l.assignment_id, l.attempt_id, coalesce(a.title, q.title) as title, l.item, l.coins_delta, l.gems_delta, l.at,
                       l.correct,
                       sum(l.coins_delta) filter (where l.kind in ('EARN', 'REDO', 'PRACTICE', 'PRACFIX'))
                           over (partition by l.day order by l.at, l.id) as day_coins,
                       max(l.correct) over (partition by coalesce(l.assignment_id, pa.quiz_id || '|' || coalesce(pa.policy_snapshot ->> 'part', '0'))
                           order by l.at, l.id rows between unbounded preceding and 1 preceding) as best_before
                from student_wallet_ledger l
                left join lms_assignments a on a.tenant_id = l.tenant_id and a.id = l.assignment_id
                left join lms_attempts pa on pa.tenant_id = l.tenant_id and pa.id = l.attempt_id and l.kind in ('PRACTICE', 'PRACFIX')
                left join lms_quizzes q on q.tenant_id = pa.tenant_id and q.id = pa.quiz_id
                where l.tenant_id = :t and l.student_id = :s
                order by l.at desc, l.id desc limit :limit
                """, key(tenantId, studentId).addValue("limit", limit), (rs, n) -> {
            // A rushed refund is stored with the hand-in's kind (it counts toward that day's cap); only its id tells it apart.
            String refund = StudentRankService.id(tenantId, studentId, "wallet", "RUSHFIX", rs.getString("assignment_id"), rs.getString("attempt_id"));
            return new WalletEventResponse(rs.getString("id"), refund.equals(rs.getString("id")) ? "RUSHFIX" : rs.getString("kind"),
                    rs.getString("title"), rs.getString("item"), rs.getInt("coins_delta"), rs.getInt("gems_delta"),
                    offset(instant(rs, "at")).toString(),
                    WalletEngine.zeroReason(rs.getString("kind"), rs.getInt("coins_delta"), rs.getInt("correct"),
                            rs.getObject("best_before", Integer.class), rs.getInt("day_coins")));
        });
    }

    /** The stored outfit as a list. */
    static List<String> worn(String stored) {
        return stored == null || stored.isBlank() ? List.of() : List.of(stored.split(","));
    }

    private String requireStudent(String tenantId, String userId) {
        StudentIdentity student = identities.byAuthUser(tenantId, userId);
        if (!student.exists()) throw new ResourceNotFoundException("Authenticated student was not found.");
        return student.studentId();
    }

    private static MapSqlParameterSource key(String tenantId, String studentId) {
        return new MapSqlParameterSource("t", tenantId).addValue("s", studentId);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime offset(Instant at) {
        return at == null ? null : OffsetDateTime.ofInstant(at, LeaderboardXp.ZONE);
    }
}
