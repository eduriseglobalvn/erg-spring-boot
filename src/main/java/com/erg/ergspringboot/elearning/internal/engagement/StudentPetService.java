package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetHatchStatsResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Event;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Result;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Row;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.State;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The student PET (V214): appends the rank facts to its ledger with {@link PetEngine}, and the student's own reads and actions. */
@Service
public class StudentPetService {

    static final int RECENT = 10;
    static final int NAME_MAX = 20;

    private static final String ROW = "from student_pet where tenant_id = :t and student_id = :s";

    private final LmsStudentIdentityLookup identities;
    private final NamedParameterJdbcTemplate jdbc;

    public StudentPetService(LmsStudentIdentityLookup identities, JdbcTemplate jdbc) {
        this.identities = identities;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /**
     * Appends the facts of {@code season} not in the ledger yet (a MISSED after a written SUBMIT is skipped, like the rank);
     * serialized per student by the row lock. Runs inside the rank recompute and before each read.
     * shortcut: only the given season is read, so a fact left unwritten at a season roll-over is dropped; widen the window if it matters.
     */
    @Transactional
    public void append(String tenantId, String studentId, Season season) {
        MapSqlParameterSource key = key(tenantId, studentId);
        jdbc.update("insert into student_pet (tenant_id, student_id) values (:t, :s) on conflict do nothing", key);
        State start = jdbc.query("select warmth, hatched_at, growth, seeds, sad " + ROW + " for update", key, rs -> {
            rs.next();
            return new State(rs.getInt(1), instant(rs, "hatched_at"), rs.getInt(3), rs.getInt(4), rs.getBoolean(5));
        });
        Set<String> written = new HashSet<>(jdbc.query("select assignment_id || '|' || kind from student_pet_ledger "
                + "where tenant_id = :t and student_id = :s and assignment_id is not null", key, (rs, n) -> rs.getString(1)));
        List<Event> events = jdbc.query(StudentRankService.FACTS, StudentRankService.factParams(tenantId, studentId,
                        season.start().toOffsetDateTime(), season.end().toOffsetDateTime()), (rs, n) -> event(rs)).stream()
                .filter(e -> !written.contains(e.assignmentId() + "|" + e.kind()) && !written.contains(e.assignmentId() + "|SUBMIT"))
                .toList();
        if (events.isEmpty()) return;
        Result result = PetEngine.run(start, events);
        jdbc.batchUpdate("""
                insert into student_pet_ledger (id, tenant_id, student_id, assignment_id, kind, score10, late, early, warmth_delta,
                    growth_delta, seeds_delta, bonus_pct, at)
                values (:id, :t, :s, :assignment, :kind, :score, :late, :early, :warmth, :growth, :seeds, :bonus, cast(:at as timestamptz))
                """, result.rows().stream().map(row -> ledgerRow(key, row)).toArray(SqlParameterSource[]::new));
        State state = result.state();
        boolean hatchedNow = !start.hatched() && state.hatched();
        jdbc.update("""
                update student_pet set warmth = :warmth, hatched_at = cast(:hatchedAt as timestamptz), growth = :growth, seeds = :seeds,
                    sad = :sad, fed_at = case when :hatchedNow then cast(:hatchedAt as timestamptz) else fed_at end,
                    fullness = case when :hatchedNow then 100 else fullness end, updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("warmth", state.warmth()).addValue("hatchedAt", offset(state.hatchedAt()))
                .addValue("growth", state.growth()).addValue("seeds", state.seeds()).addValue("sad", state.sad())
                .addValue("hatchedNow", hatchedNow));
    }

    /** The viewer's PET, brought up to date first; an egg at 0 degrees before any fact. */
    @Transactional
    public StudentPetResponse myPet(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        append(tenantId, studentId, Season.at(Instant.now()));
        return read(tenantId, studentId);
    }

    /** Once, after the hatch. */
    @Transactional
    public StudentPetResponse choose(String tenantId, String userId, String species, String name) {
        String studentId = requireStudent(tenantId, userId);
        if (species == null || !PetEngine.SPECIES.contains(species)) throw new BadRequestException("Unknown PET species.");
        String trimmed = name == null || name.isBlank() ? null : name.strip();
        if (trimmed != null && trimmed.length() > NAME_MAX) throw new BadRequestException("The PET name is too long.");
        int updated = jdbc.update("""
                update student_pet set species = :species, name = :name, updated_at = now()
                where tenant_id = :t and student_id = :s and hatched_at is not null and species is null
                """,
                new MapSqlParameterSource(key(tenantId, studentId).getValues()).addValue("species", species).addValue("name", trimmed));
        if (updated == 0) throw new ConflictException("The PET is not hatched yet or was already chosen.");
        return read(tenantId, studentId);
    }

    /** One seed: +25 fullness (only when not full), +2 growth. */
    @Transactional
    public StudentPetResponse feed(String tenantId, String userId) {
        String studentId = requireStudent(tenantId, userId);
        MapSqlParameterSource key = key(tenantId, studentId);
        Instant now = Instant.now();
        int[] pet = jdbc.query("select fullness, fed_at, seeds " + ROW + " and hatched_at is not null for update", key,
                rs -> rs.next() ? new int[] {PetEngine.fullness(rs.getInt(1), instant(rs, "fed_at"), now), rs.getInt(3)} : null);
        if (pet == null) throw new ConflictException("The PET is not hatched yet.");
        if (pet[1] < 1) throw new ConflictException("No seeds left.");
        if (pet[0] >= 100) throw new ConflictException("The PET is full.");
        jdbc.update("""
                update student_pet set fullness = :fullness, fed_at = cast(:now as timestamptz), seeds = seeds - 1, growth = growth + :growth,
                    updated_at = now()
                where tenant_id = :t and student_id = :s
                """, new MapSqlParameterSource(key.getValues()).addValue("fullness", Math.min(100, pet[0] + PetEngine.FEED_FULLNESS))
                .addValue("now", offset(now)).addValue("growth", PetEngine.FEED_GROWTH));
        jdbc.update("""
                insert into student_pet_ledger (id, tenant_id, student_id, kind, growth_delta, seeds_delta, at)
                values (:id, :t, :s, 'FEED', :growth, -1, cast(:now as timestamptz))
                """, new MapSqlParameterSource(key.getValues()).addValue("id", UUID.randomUUID().toString())
                .addValue("growth", PetEngine.FEED_GROWTH).addValue("now", offset(now)));
        return read(tenantId, studentId);
    }

    private StudentPetResponse read(String tenantId, String studentId) {
        MapSqlParameterSource key = key(tenantId, studentId);
        Instant now = Instant.now();
        StudentPetResponse pet = jdbc.query("select * " + ROW, key, rs -> {
            if (!rs.next()) return null;
            State state = new State(rs.getInt("warmth"), instant(rs, "hatched_at"), rs.getInt("growth"), rs.getInt("seeds"), rs.getBoolean("sad"));
            int stage = PetEngine.stage(state.growth());
            return new StudentPetResponse(state.warmth(), state.hatched(), text(state.hatchedAt()), rs.getString("species"), rs.getString("name"),
                    state.growth(), stage, PetEngine.STAGE_FROM.get(stage - 1),
                    stage < PetEngine.STAGE_FROM.size() ? PetEngine.STAGE_FROM.get(stage) : null, PetEngine.bonusPct(state), state.seeds(),
                    state.hatched() ? PetEngine.fullness(rs.getInt("fullness"), instant(rs, "fed_at"), now) : 0, state.sad(), null, List.of());
        });
        if (pet == null) return new StudentPetResponse(0, false, null, null, null, 0, 1, 0, PetEngine.STAGE_FROM.get(1), 0, 0, 0, false, null, List.of());
        PetHatchStatsResponse stats = !pet.hatched() ? null : jdbc.query("""
                select count(*) filter (where not l.late), avg(l.score10), count(*) filter (where l.early)
                from student_pet_ledger l join student_pet p on p.tenant_id = l.tenant_id and p.student_id = l.student_id
                where l.tenant_id = :t and l.student_id = :s and l.kind = 'SUBMIT' and l.at <= p.hatched_at
                """, key, rs -> {
            rs.next();
            Object average = rs.getObject(2);
            return new PetHatchStatsResponse(rs.getInt(1), average == null ? null : Math.round(((Number) average).doubleValue() * 10) / 10.0, rs.getInt(3));
        });
        List<PetEventResponse> recent = jdbc.query("""
                select l.id, l.kind, l.assignment_id, a.title, l.warmth_delta, l.growth_delta, l.seeds_delta, l.bonus_pct, l.at
                from student_pet_ledger l
                left join lms_assignments a on a.tenant_id = l.tenant_id and a.id = l.assignment_id
                where l.tenant_id = :t and l.student_id = :s
                order by l.at desc, l.id desc limit %d
                """.formatted(RECENT), key, (rs, n) -> new PetEventResponse(rs.getString("id"), rs.getString("kind"), rs.getString("assignment_id"),
                rs.getString("title"), rs.getInt("warmth_delta"), rs.getInt("growth_delta"), rs.getInt("seeds_delta"), rs.getInt("bonus_pct"),
                text(instant(rs, "at"))));
        return new StudentPetResponse(pet.warmth(), pet.hatched(), pet.hatchedAt(), pet.species(), pet.name(), pet.growth(), pet.stage(),
                pet.stageFrom(), pet.nextStageAt(), pet.bonusPct(), pet.seeds(), pet.fullness(), pet.sad(), stats, recent);
    }

    private static Event event(ResultSet rs) throws SQLException {
        String assignmentId = rs.getString("assignment_id");
        Instant at = instant(rs, "at");
        if ("MISSED".equals(rs.getString("kind"))) return Event.missed(assignmentId, at);
        Instant opened = instant(rs, "opened_at");
        Object score = rs.getObject("score");
        Object max = rs.getObject("max_score");
        Object percent = rs.getObject("percent");
        double score10 = StudentRankService.score10(score == null ? null : ((Number) score).doubleValue(),
                max == null ? null : ((Number) max).doubleValue(), percent == null ? null : ((Number) percent).doubleValue());
        return Event.submit(assignmentId, at, score10, rs.getBoolean("late"),
                opened != null && at.isBefore(opened.plus(PetEngine.EARLY_WITHIN)));
    }

    private static SqlParameterSource ledgerRow(MapSqlParameterSource key, Row row) {
        Event event = row.event();
        boolean submit = "SUBMIT".equals(event.kind());
        return new MapSqlParameterSource(key.getValues())
                .addValue("id", StudentRankService.id((String) key.getValue("t"), (String) key.getValue("s"), "pet", event.assignmentId(), event.kind()))
                .addValue("assignment", event.assignmentId()).addValue("kind", event.kind()).addValue("score", submit ? event.score10() : null)
                .addValue("late", event.late()).addValue("early", event.early()).addValue("warmth", row.warmthDelta())
                .addValue("growth", row.growthDelta()).addValue("seeds", row.seedsDelta()).addValue("bonus", row.bonusPct())
                .addValue("at", offset(event.at()));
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

    private static String text(Instant at) {
        return at == null ? null : offset(at).toString();
    }
}
