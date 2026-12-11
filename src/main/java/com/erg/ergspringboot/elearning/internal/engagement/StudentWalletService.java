package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentWalletResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.WalletEventResponse;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.elearning.internal.engagement.WalletEngine.Item;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The student's coins and gems (V234, {@link WalletEngine}). Like the rank and PET ledgers the wallet ledger is final: each read
 * appends the hand-ins not written yet, from the rank's own facts ({@link StudentRankService#FACTS} for first hand-ins,
 * {@link StudentRankService#REDOS} for improving redos), so coins never disagree with the rank. Buying locks the wallet row.
 */
@Service
public class StudentWalletService {

    /** 00:00 12/12/2026 in Asia/Ho_Chi_Minh: hand-ins before it earn nothing, so everyone starts at 0. */
    static final Instant COIN_START = Instant.parse("2026-12-11T17:00:00Z");
    static final int RECENT = 20;

    private static final String ROW = "from student_wallet where tenant_id = :t and student_id = :s";

    private final LmsStudentIdentityLookup identities;
    private final StudentPetService pets;
    private final NamedParameterJdbcTemplate jdbc;
    private Instant coinStart = COIN_START;

    public StudentWalletService(LmsStudentIdentityLookup identities, StudentPetService pets, JdbcTemplate jdbc) {
        this.identities = identities;
        this.pets = pets;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /** Tests only. */
    void coinStart(Instant start) {
        this.coinStart = start;
    }

    private record Earned(String kind, String assignmentId, String attemptId, Instant at, int correct, double score10, boolean late,
                          boolean rushed) { }

    /** The viewer's wallet, brought up to date first. */
    @Transactional
    public StudentWalletResponse myWallet(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId);
        return read(tenantId, studentId);
    }

    /** A wearable (WalletEngine.ITEMS, once) or the food (+fullness on the hatched PET, now). */
    @Transactional
    public StudentWalletResponse buy(String tenantId, String userId, String item) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId);
        MapSqlParameterSource key = key(tenantId, studentId);
        int[] wallet = jdbc.query("select coins, gems " + ROW + " for update", key, rs -> {
            rs.next();
            return new int[] {rs.getInt(1), rs.getInt(2)};
        });
        boolean food = WalletEngine.FOOD.equals(item);
        Item wear = item == null ? null : WalletEngine.ITEMS.get(item);
        if (!food && wear == null) throw new BadRequestException("Unknown shop item.");
        int coins = food ? WalletEngine.FOOD_COINS : wear.coins();
        int gems = food ? 0 : wear.gems();
        if (wallet[0] < coins || wallet[1] < gems) throw new ConflictException("Not enough coins or gems.");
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
        Instant now = Instant.now();
        jdbc.update("""
                insert into student_wallet_ledger (id, tenant_id, student_id, kind, item, coins_delta, gems_delta, day, at)
                values (:id, :t, :s, 'BUY', :item, :coins, :gems, :day, cast(:at as timestamptz))
                """, new MapSqlParameterSource(key.getValues()).addValue("id", UUID.randomUUID().toString()).addValue("item", item)
                .addValue("coins", -coins).addValue("gems", -gems).addValue("day", PetEngine.day(now)).addValue("at", offset(now)));
        jdbc.update("update student_wallet set coins = coins - :coins, gems = gems - :gems, updated_at = now() where tenant_id = :t and student_id = :s",
                new MapSqlParameterSource(key.getValues()).addValue("coins", coins).addValue("gems", gems));
        return read(tenantId, studentId);
    }

    /** The whole outfit: owned items, at most one per slot; an empty list undresses. */
    @Transactional
    public StudentWalletResponse wear(String tenantId, String userId, List<String> items) {
        String studentId = requireStudent(tenantId, userId);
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

    /** Appends the hand-ins and streak rewards from {@link #COIN_START} on that are not in the ledger yet; serialized by the row lock. */
    void append(String tenantId, String studentId) {
        Season season = Season.at(Instant.now());
        pets.append(tenantId, studentId, season);
        MapSqlParameterSource key = key(tenantId, studentId);
        jdbc.update("insert into student_wallet (tenant_id, student_id) values (:t, :s) on conflict do nothing", key);
        jdbc.query("select 1 " + ROW + " for update", key, ResultSet::next);

        Set<String> written = new HashSet<>();
        Map<String, Integer> best = new HashMap<>();
        Map<LocalDate, Integer> perDay = new HashMap<>();
        jdbc.query("""
                select id, kind, assignment_id, correct, coins_delta, day from student_wallet_ledger
                where tenant_id = :t and student_id = :s and kind in ('EARN', 'REDO', 'STREAK')
                """, key, rs -> {
            written.add(rs.getString("id"));
            if ("STREAK".equals(rs.getString("kind"))) return;
            best.merge(rs.getString("assignment_id"), rs.getInt("correct"), Math::max);
            perDay.merge(rs.getObject("day", LocalDate.class), rs.getInt("coins_delta"), Integer::sum);
        });

        Instant from = season.countedFrom().toInstant().isAfter(coinStart) ? season.countedFrom().toInstant() : coinStart;
        MapSqlParameterSource params = StudentRankService.factParams(tenantId, studentId, OffsetDateTime.ofInstant(from, LeaderboardXp.ZONE),
                season.end().toOffsetDateTime());
        List<Earned> events = new ArrayList<>(jdbc.query(StudentRankService.FACTS, params, (rs, n) -> earned(rs, null)));
        events.addAll(jdbc.query(StudentRankService.REDOS, params, (rs, n) -> earned(rs, rs.getString("attempt_id"))));
        events.removeIf(e -> e == null || e.at().isBefore(from));
        events.sort(Comparator.comparing(Earned::at).thenComparing(Earned::kind));
        Set<String> withDue = events.isEmpty() ? Set.of() : new HashSet<>(jdbc.queryForList(
                "select id from lms_assignments where tenant_id = :t and due_at is not null and id in (:ids)",
                new MapSqlParameterSource("t", tenantId).addValue("ids", events.stream().map(Earned::assignmentId).distinct().toList()),
                String.class));

        int coins = 0;
        int gems = 0;
        for (Earned e : events) {
            String id = StudentRankService.id(tenantId, studentId, "wallet", e.kind(), e.assignmentId(), e.attemptId());
            if (written.contains(id)) continue;
            boolean redo = "REDO".equals(e.kind());
            // A redo of an assignment first handed in before COIN_START has no baseline here and earns nothing.
            if (redo && !best.containsKey(e.assignmentId())) continue;
            LocalDate day = PetEngine.day(e.at());
            int raw = redo ? WalletEngine.redo(e.correct(), best.get(e.assignmentId()), e.rushed())
                    : WalletEngine.first(e.correct(), e.score10(), withDue.contains(e.assignmentId()) && !e.late(), e.rushed());
            int delta = WalletEngine.capped(raw, perDay.getOrDefault(day, 0));
            best.merge(e.assignmentId(), e.correct(), Math::max);
            perDay.merge(day, delta, Integer::sum);
            coins += delta;
            insert(key, id, e.kind(), e.assignmentId(), e.attemptId(), e.correct(), delta, 0, day, e.at());
        }
        // Streak rewards ride on the PET ledger's STREAK rows (one per day the streak grows).
        List<Object[]> streaks = jdbc.query("""
                select id, streak, at from student_pet_ledger
                where tenant_id = :t and student_id = :s and kind = 'STREAK' and streak in (:lengths) and at >= cast(:from as timestamptz)
                """, new MapSqlParameterSource(key.getValues()).addValue("from", offset(coinStart))
                .addValue("lengths", lengths()), (rs, n) -> new Object[] {rs.getString("id"), rs.getInt("streak"), instant(rs, "at")});
        for (Object[] row : streaks) {
            String id = StudentRankService.id(tenantId, studentId, "wallet", "STREAK", (String) row[0]);
            if (written.contains(id)) continue;
            int addCoins = WalletEngine.STREAK_COINS.getOrDefault((Integer) row[1], 0);
            int addGems = WalletEngine.STREAK_GEMS.getOrDefault((Integer) row[1], 0);
            coins += addCoins;
            gems += addGems;
            Instant at = (Instant) row[2];
            insert(key, id, "STREAK", null, null, (Integer) row[1], addCoins, addGems, PetEngine.day(at), at);
        }
        if (coins != 0 || gems != 0) {
            jdbc.update("update student_wallet set coins = coins + :coins, gems = gems + :gems, updated_at = now() where tenant_id = :t and student_id = :s",
                    new MapSqlParameterSource(key.getValues()).addValue("coins", coins).addValue("gems", gems));
        }
    }

    private static List<Integer> lengths() {
        Set<Integer> lengths = new HashSet<>(WalletEngine.STREAK_COINS.keySet());
        lengths.addAll(WalletEngine.STREAK_GEMS.keySet());
        return List.copyOf(lengths);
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
        long answers = rs.getLong("answer_count");
        // Without graded answers (a hand-graded quiz) the score ratio of the question count stands in.
        int correct = answers > 0 ? (int) rs.getLong("correct_count") : (int) Math.floor(score10 / 10 * (total == null ? 0 : total) + 1e-9);
        boolean rushed = score10 < 8 && RankEngine.rushedTime(startedAt, at, limit == null ? null : limit.intValue(), total);
        return new Earned(attemptId == null ? "EARN" : "REDO", rs.getString("assignment_id"), attemptId, at, correct, score10,
                rs.getBoolean("late"), rushed);
    }

    private StudentWalletResponse read(String tenantId, String studentId) {
        MapSqlParameterSource key = key(tenantId, studentId);
        Object[] wallet = jdbc.query("select coins, gems, worn " + ROW, key,
                rs -> rs.next() ? new Object[] {rs.getInt(1), rs.getInt(2), rs.getString(3)} : new Object[] {0, 0, null});
        Integer today = jdbc.queryForObject("""
                select coalesce(sum(coins_delta), 0) from student_wallet_ledger
                where tenant_id = :t and student_id = :s and kind in ('EARN', 'REDO') and day = :day
                """, new MapSqlParameterSource(key.getValues()).addValue("day", LocalDate.now(LeaderboardXp.ZONE)), Integer.class);
        List<String> owned = jdbc.queryForList("select item from student_pet_item where tenant_id = :t and student_id = :s order by bought_at, item",
                key, String.class);
        List<WalletEventResponse> recent = jdbc.query("""
                select l.id, l.kind, a.title, l.item, l.coins_delta, l.gems_delta, l.at
                from student_wallet_ledger l
                left join lms_assignments a on a.tenant_id = l.tenant_id and a.id = l.assignment_id
                where l.tenant_id = :t and l.student_id = :s
                order by l.at desc, l.id desc limit %d
                """.formatted(RECENT), key, (rs, n) -> new WalletEventResponse(rs.getString("id"), rs.getString("kind"), rs.getString("title"),
                rs.getString("item"), rs.getInt("coins_delta"), rs.getInt("gems_delta"), offset(instant(rs, "at")).toString()));
        return new StudentWalletResponse((Integer) wallet[0], (Integer) wallet[1], today == null ? 0 : today, WalletEngine.DAILY_CAP, owned,
                worn((String) wallet[2]), recent);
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
