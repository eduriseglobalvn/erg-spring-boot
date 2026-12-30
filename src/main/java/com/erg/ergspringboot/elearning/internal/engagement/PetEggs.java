package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Egg;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Adds a bought or gift egg: its rarity and species are drawn at once, under the admin's egg events running now. */
final class PetEggs {

    private static final Random DRAW = new SecureRandom();

    private final NamedParameterJdbcTemplate jdbc;
    private final RankSeasons seasons;
    private final Clock clock;

    PetEggs(NamedParameterJdbcTemplate jdbc, RankSeasons seasons, Clock clock) {
        this.jdbc = jdbc;
        this.seasons = seasons;
        this.clock = clock;
    }

    /**
     * Stores a new egg of the student in {@code key} (:t, :s) and returns its id; {@code rarity} null rolls it, and the EGG_LEGEND
     * event of that roll is kept on the row so support can explain the result. The element and species stay on the server until the
     * hatch, and a rolled egg (random or, with {@code pool} TET, Tết) climbs ({@link PetEngine#shownRarity}) instead of telling its rarity.
     */
    String add(MapSqlParameterSource key, Map<String, List<String>> pool, String rarity) {
        RankSeasons.Running legend = rarity != null ? null
                : seasons.running((String) key.getValue("t"), RankSeasons.EGG_LEGEND, clock.instant()).stream().findFirst().orElse(null);
        Map<String, Double> weights = seasons.running((String) key.getValue("t"), RankSeasons.EGG_SPECIES, clock.instant()).stream()
                .collect(Collectors.toMap(RankSeasons.Running::species, RankSeasons.Running::multiplier, Math::max));
        Egg egg = rarity == null ? PetEngine.randomEgg(pool, legend == null ? 1 : legend.multiplier(), weights, DRAW)
                : PetEngine.egg(pool, rarity, weights, DRAW);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, legend_event_id, species, climbs, element_hidden)
                values (:id, :t, :s, :element, :rarity, :need, :legend, :species, :climbs, true)
                """, new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("element", egg.element())
                .addValue("rarity", egg.rarity()).addValue("need", PetEngine.need(egg.rarity()))
                .addValue("legend", legend == null ? null : legend.id()).addValue("species", egg.species())
                .addValue("climbs", rarity == null));
        return id;
    }

    /** The egg as the student sees it: a climbing one at its present tier, an element only on eggs sold before V271, else empty. */
    static PetEggResponse shown(ResultSet rs) throws SQLException {
        int warmth = rs.getInt("warmth");
        boolean climbs = rs.getBoolean("climbs");
        String rarity = climbs ? PetEngine.shownRarity(rs.getString("rarity"), warmth) : rs.getString("rarity");
        return new PetEggResponse(rs.getString("id"), rs.getBoolean("element_hidden") ? "" : rs.getString("element"), rarity, warmth,
                climbs ? PetEngine.need(rarity) : rs.getInt("need"), rs.getBoolean("incubating"), climbs,
                rs.getString("species") != null && PetEngine.TET_SPECIES.contains(rs.getString("species")));
    }

    /** The species of an egg being opened. */
    static String hatch(Egg egg) {
        return PetEngine.hatch(egg, DRAW);
    }
}
