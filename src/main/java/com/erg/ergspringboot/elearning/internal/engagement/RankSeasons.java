package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Boost;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The tenant's rank calendar (BUG-100): the school-year seasons cut by the admin's resets, and the XP multipliers of its events. */
@Component
public class RankSeasons {

    private final NamedParameterJdbcTemplate jdbc;

    public RankSeasons(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    public Season at(String tenantId, Instant at) {
        return Season.at(at, resets(tenantId));
    }

    List<LocalDate> resets(String tenantId) {
        return jdbc.query("select starts_on from student_rank_reset where tenant_id = :t order by starts_on", Map.of("t", tenantId),
                (rs, n) -> rs.getObject(1, LocalDate.class));
    }

    /** An admin pause of rank or PET (exam weeks): what happens in [from, to) earns and costs nothing; {@code to} null = still paused. */
    public record Pause(Instant from, Instant to) {
        boolean covers(Instant at) {
            return at != null && !at.isBefore(from) && (to == null || at.isBefore(to));
        }
    }

    public static final String RANK = "RANK";
    public static final String PET = "PET";

    public List<Pause> pauses(String tenantId, String scope) {
        return jdbc.query("select starts_at, ends_at from engagement_pause where tenant_id = :t and scope = :s order by starts_at",
                Map.of("t", tenantId, "s", scope), (rs, n) -> {
                    OffsetDateTime to = rs.getObject(2, OffsetDateTime.class);
                    return new Pause(rs.getObject(1, OffsetDateTime.class).toInstant(), to == null ? null : to.toInstant());
                });
    }

    static boolean paused(List<Pause> pauses, Instant at) {
        return pauses.stream().anyMatch(p -> p.covers(at));
    }

    /** Whether any pause overlaps [from, to): a day the pause touches costs no PET hunger. */
    static boolean touches(List<Pause> pauses, Instant from, Instant to) {
        return pauses.stream().anyMatch(p -> p.from().isBefore(to) && (p.to() == null || p.to().isAfter(from)));
    }

    public boolean pausedNow(String tenantId, String scope) {
        return paused(pauses(tenantId, scope), Instant.now());
    }

    /** While an admin has paused the PET, a tab left open must not play on: every action is refused, only reads go through. */
    void requirePetOpen(String tenantId) {
        if (pausedNow(tenantId, PET)) throw new ConflictException("The PET is paused.");
    }

    /** Kinds of admin event: XP boosts the rank, the EGG_* ones only the PET eggs (V254). */
    static final String XP = "XP";
    static final String EGG_LEGEND = "EGG_LEGEND";
    static final String EGG_SPEED = "EGG_SPEED";
    static final String EGG_SPECIES = "EGG_SPECIES";

    /** The boosts of the events of {@code kind}. */
    List<Boost> boosts(String tenantId, String kind) {
        return jdbc.query("select starts_at, ends_at, multiplier from student_rank_event where tenant_id = :t and kind = :k and multiplier > 1",
                Map.of("t", tenantId, "k", kind), (rs, n) -> new Boost(rs.getObject(1, OffsetDateTime.class).toInstant(),
                        rs.getObject(2, OffsetDateTime.class).toInstant(), rs.getDouble(3)));
    }

    record Running(String id, String species, double multiplier) { }

    /** The boosting events of {@code kind} running at {@code at}, the biggest multiplier first. */
    List<Running> running(String tenantId, String kind, Instant at) {
        return jdbc.query("""
                select id, species, multiplier from student_rank_event
                where tenant_id = :t and kind = :k and multiplier > 1 and starts_at <= :at and ends_at > :at
                order by multiplier desc, id
                """, Map.of("t", tenantId, "k", kind, "at", at.atOffset(ZoneOffset.UTC)),
                (rs, n) -> new Running(rs.getString(1), rs.getString(2), rs.getDouble(3)));
    }
}
