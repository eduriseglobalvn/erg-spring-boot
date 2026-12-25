package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.elearning.internal.engagement.PetEngine.Egg;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** The two draws of a bought or gift egg, under the admin's egg events running now: its rarity when added, its species when opened. */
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
     * event of that roll is kept on the row so support can explain the result.
     */
    String add(MapSqlParameterSource key, String rarity, boolean weekly) {
        RankSeasons.Running legend = weekly || rarity != null ? null
                : seasons.running((String) key.getValue("t"), RankSeasons.EGG_LEGEND, clock.instant()).stream().findFirst().orElse(null);
        Egg egg = weekly ? PetEngine.weeklyEgg(LocalDate.now(clock.withZone(LeaderboardXp.ZONE)))
                : rarity == null ? PetEngine.randomEgg(legend == null ? 1 : legend.multiplier(), DRAW) : PetEngine.egg(rarity, DRAW);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, legend_event_id)
                values (:id, :t, :s, :element, :rarity, :need, :legend)
                """, new MapSqlParameterSource(key.getValues()).addValue("id", id).addValue("element", egg.element())
                .addValue("rarity", egg.rarity()).addValue("need", PetEngine.need(egg.rarity()))
                .addValue("legend", legend == null ? null : legend.id()));
        return id;
    }

    /** Draws the species of an egg being opened, with the weights of the EGG_SPECIES events. */
    String hatch(String tenantId, Egg egg) {
        return PetEngine.hatch(egg, seasons.running(tenantId, RankSeasons.EGG_SPECIES, clock.instant()).stream()
                .collect(Collectors.toMap(RankSeasons.Running::species, RankSeasons.Running::multiplier, Math::max)), DRAW);
    }
}
