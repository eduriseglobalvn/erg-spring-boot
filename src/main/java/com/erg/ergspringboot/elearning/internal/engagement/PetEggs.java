package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Egg;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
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
     * event of that roll is kept on the row so support can explain the result. The species stays on the server until the hatch. The weekly
     * egg holds the one species of its element, so no species event moves it.
     */
    String add(MapSqlParameterSource key, String rarity, boolean weekly) {
        RankSeasons.Running legend = weekly || rarity != null ? null
                : seasons.running((String) key.getValue("t"), RankSeasons.EGG_LEGEND, clock.instant()).stream().findFirst().orElse(null);
        Map<String, Double> weights = seasons.running((String) key.getValue("t"), RankSeasons.EGG_SPECIES, clock.instant()).stream()
                .collect(Collectors.toMap(RankSeasons.Running::species, RankSeasons.Running::multiplier, Math::max));
        Egg egg = weekly ? PetEngine.weeklyEgg(LocalDate.now(clock.withZone(LeaderboardXp.ZONE)))
                : rarity == null ? PetEngine.randomEgg(legend == null ? 1 : legend.multiplier(), weights, DRAW)
                : PetEngine.egg(rarity, weights, DRAW);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, legend_event_id, species)
                values (:id, :t, :s, :element, :rarity, :need, :legend, :species)
                """, new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("element", egg.element())
                .addValue("rarity", egg.rarity()).addValue("need", PetEngine.need(egg.rarity()))
                .addValue("legend", legend == null ? null : legend.id()).addValue("species", egg.species()));
        return id;
    }

    /** The species of an egg being opened. */
    static String hatch(Egg egg) {
        return PetEngine.hatch(egg, DRAW);
    }
}
