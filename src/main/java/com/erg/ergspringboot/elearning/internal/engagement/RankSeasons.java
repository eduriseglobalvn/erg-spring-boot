package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Boost;
import com.erg.ergspringboot.elearning.internal.engagement.RankEngine.Season;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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

    List<Boost> boosts(String tenantId) {
        return jdbc.query("select starts_at, ends_at, multiplier from student_rank_event where tenant_id = :t and multiplier > 1",
                Map.of("t", tenantId), (rs, n) -> new Boost(rs.getObject(1, OffsetDateTime.class).toInstant(),
                        rs.getObject(2, OffsetDateTime.class).toInstant(), rs.getDouble(3)));
    }
}
