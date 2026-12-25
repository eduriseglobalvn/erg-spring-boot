package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankEventResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankResetResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.RankSettingsResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * BUG-100: the admin's rank resets (a new season with 5 placement games starts on the date) and events (an XP multiplier over a time
 * range, or 1 for a notice only; an EGG_* event changes the PET eggs instead). The ledger is final: a change only counts for hand-ins after it.
 */
@Service
public class RankSettingsService {

    static final double MAX_MULTIPLIER = 3;
    private static final Set<String> KINDS = Set.of(RankSeasons.XP, RankSeasons.EGG_LEGEND, RankSeasons.EGG_SPEED, RankSeasons.EGG_SPECIES);

    private final NamedParameterJdbcTemplate jdbc;
    private final StudentRankReader reader;
    private final RankSeasons seasons;

    public RankSettingsService(JdbcTemplate jdbc, StudentRankReader reader, RankSeasons seasons) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.reader = reader;
        this.seasons = seasons;
    }

    @Transactional(readOnly = true)
    public RankSettingsResponse settings(String tenantId) {
        return new RankSettingsResponse(reader.resets(tenantId), reader.events(tenantId, false), seasons.pausedNow(tenantId, RankSeasons.RANK),
                seasons.pausedNow(tenantId, RankSeasons.PET));
    }

    /**
     * Turns the RANK or PET pause on (a window from now) or off (closes the open window). What happens inside a window earns and costs
     * nothing, and turning it off charges nothing back: the facts of the window are skipped for good.
     */
    @Transactional
    public RankSettingsResponse setPause(String tenantId, String userId, String scope, boolean paused) {
        if (!RankSeasons.RANK.equals(scope) && !RankSeasons.PET.equals(scope)) throw new BadRequestException("scope must be RANK or PET.");
        MapSqlParameterSource p = params(tenantId).addValue("scope", scope);
        if (paused) {
            jdbc.update("""
                    insert into engagement_pause (tenant_id, scope, starts_at, created_by) values (:t, :scope, now(), :by)
                    on conflict do nothing
                    """, p.addValue("by", userId));
        } else {
            jdbc.update("update engagement_pause set ends_at = now() where tenant_id = :t and scope = :scope and ends_at is null", p);
        }
        return settings(tenantId);
    }

    /** Creates or edits a reset; only a day after today, so no season that already started is cut again. */
    @Transactional
    public RankResetResponse saveReset(String tenantId, String userId, String startsOn, String name, String announcement) {
        LocalDate day = futureDay(startsOn);
        if (day.getMonthValue() == 9 && day.getDayOfMonth() == 1) throw new BadRequestException("1/9 already starts a new season.");
        jdbc.update("""
                insert into student_rank_reset (tenant_id, starts_on, name, announcement, created_by, created_at)
                values (:t, :d, :name, :note, :by, now())
                on conflict (tenant_id, starts_on) do update set name = excluded.name, announcement = excluded.announcement
                """, params(tenantId).addValue("d", day).addValue("name", trim(name, 120)).addValue("note", trim(announcement, 2000))
                .addValue("by", userId));
        return new RankResetResponse(day.toString(), trim(name, 120), trim(announcement, 2000));
    }

    @Transactional
    public boolean deleteReset(String tenantId, String startsOn) {
        return jdbc.update("delete from student_rank_reset where tenant_id = :t and starts_on = :d",
                params(tenantId).addValue("d", futureDay(startsOn))) > 0;
    }

    /**
     * {@code id} null: a new event. {@code kind} null: XP, or on an edit the stored kind and species, so a client that does not know
     * kinds cannot turn an egg event into an XP one.
     */
    @Transactional
    public RankEventResponse saveEvent(String tenantId, String userId, String id, String title, String note, String startsAt, String endsAt,
                                       Double multiplier, String kind, String species) {
        String name = trim(title, 160);
        if (name == null) throw new BadRequestException("title is required.");
        OffsetDateTime from = time(startsAt, "startsAt");
        OffsetDateTime to = time(endsAt, "endsAt");
        if (!to.isAfter(from)) throw new BadRequestException("endsAt must be after startsAt.");
        double m = multiplier == null ? 1 : Math.round(multiplier * 100) / 100.0;
        if (m < 1 || m > MAX_MULTIPLIER) throw new BadRequestException("multiplier must be between 1 and 3.");
        String key = id == null || id.isBlank() ? UUID.randomUUID().toString() : id.trim();
        String pet = species == null || species.isBlank() ? null : species.trim();
        if (kind == null) {
            RankEventResponse stored = jdbc.query("select * from student_rank_event where tenant_id = :t and id = :id",
                    params(tenantId).addValue("id", key), StudentRankReader::event).stream().findFirst().orElse(null);
            kind = stored == null ? RankSeasons.XP : stored.kind();
            if (pet == null && stored != null) pet = stored.species();
        }
        if (!KINDS.contains(kind)) throw new BadRequestException("kind must be XP, EGG_LEGEND, EGG_SPEED or EGG_SPECIES.");
        if (!RankSeasons.EGG_SPECIES.equals(kind)) {
            if (pet != null) throw new BadRequestException("species only goes with kind EGG_SPECIES.");
        } else if (pet == null || !PetEngine.SPECIES.contains(pet)) {
            throw new BadRequestException("species must be a known PET species.");
        }
        jdbc.update("""
                insert into student_rank_event (tenant_id, id, title, note, starts_at, ends_at, multiplier, kind, species, created_by, created_at)
                values (:t, :id, :title, :note, :from, :to, :m, :kind, :species, :by, now())
                on conflict (tenant_id, id) do update set title = excluded.title, note = excluded.note, starts_at = excluded.starts_at,
                    ends_at = excluded.ends_at, multiplier = excluded.multiplier, kind = excluded.kind, species = excluded.species
                """, params(tenantId).addValue("id", key).addValue("title", name).addValue("note", trim(note, 2000))
                .addValue("from", from).addValue("to", to).addValue("m", m).addValue("kind", kind).addValue("species", pet).addValue("by", userId));
        return new RankEventResponse(key, name, trim(note, 2000), from.toString(), to.toString(), m, kind, pet);
    }

    @Transactional
    public boolean deleteEvent(String tenantId, String id) {
        return jdbc.update("delete from student_rank_event where tenant_id = :t and id = :id", params(tenantId).addValue("id", id == null ? "" : id)) > 0;
    }

    private static MapSqlParameterSource params(String tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    private static LocalDate futureDay(String value) {
        LocalDate day;
        try {
            day = LocalDate.parse(value == null ? "" : value.trim());
        } catch (DateTimeParseException invalid) {
            throw new BadRequestException("startsOn must be yyyy-MM-dd.");
        }
        if (!day.isAfter(LocalDate.now(LeaderboardXp.ZONE))) throw new BadRequestException("A reset can only be set or removed for a day after today.");
        return day;
    }

    private static OffsetDateTime time(String value, String field) {
        try {
            return OffsetDateTime.parse(value == null ? "" : value.trim());
        } catch (DateTimeParseException invalid) {
            throw new BadRequestException(field + " must be an ISO date-time with offset.");
        }
    }

    private static String trim(String value, int max) {
        if (value == null || value.isBlank()) return null;
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }
}
