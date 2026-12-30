package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.KeptPetResponse;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The PETs of a student beside the companion (V274) and which PETs are on screen. Keys carry :t and :s. Every write locks the
 * student_pet row first, as the append does.
 */
final class KeptPets {

    private static final String PET = "from student_pet where tenant_id = :t and student_id = :s";
    private static final String KEPT = "from student_pet_kept where tenant_id = :t and student_id = :s";

    private final NamedParameterJdbcTemplate jdbc;

    KeptPets(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Oldest first. */
    List<KeptPetResponse> list(MapSqlParameterSource key) {
        return jdbc.query("select id, species, name, growth, shown " + KEPT + " order by hatched_at, id", key, (rs, n) -> new KeptPetResponse(
                rs.getString("id"), rs.getString("species"), rs.getString("name"), rs.getInt("growth"), PetEngine.stage(rs.getInt("growth")),
                rs.getBoolean("shown")));
    }

    /** A PET just hatched, on screen while there is room. The caller holds the PET row. */
    void add(MapSqlParameterSource key, String id, String species, String name) {
        jdbc.update("insert into student_pet_kept (id, tenant_id, student_id, species, name, shown) values (:id, :t, :s, :species, :name, :shown)",
                with(key, id).addValue("species", species).addValue("name", name).addValue("shown", room(key)));
    }

    /** Makes a kept PET the companion, on screen; the companion before it is kept. It is not owed the days it was kept. */
    void raise(MapSqlParameterSource key, String id, LocalDate yesterday) {
        MapSqlParameterSource before = jdbc.query("select * " + PET + " and hatched_at is not null and species is not null for update", key,
                rs -> !rs.next() ? null : with(key, UUID.randomUUID().toString()).addValue("species", rs.getString("species"))
                        .addValue("name", rs.getString("name")).addValue("growth", rs.getInt("growth"))
                        .addValue("hatchedAt", rs.getObject("hatched_at", OffsetDateTime.class)).addValue("fullness", rs.getInt("fullness"))
                        .addValue("sad", rs.getBoolean("sad")).addValue("shown", rs.getBoolean("shown")));
        if (before == null) throw new ConflictException("The current egg hatches first.");
        int raised = jdbc.update("""
                update student_pet p set species = k.species, name = k.name, growth = k.growth, hatched_at = k.hatched_at, fullness = k.fullness,
                    sad = k.sad, shown = true, hungry_days = 0, hunger_day = cast(:day as date), updated_at = now()
                from student_pet_kept k
                where p.tenant_id = :t and p.student_id = :s and k.tenant_id = p.tenant_id and k.student_id = p.student_id and k.id = :id
                """, with(key, id).addValue("day", yesterday));
        if (raised == 0) throw new ResourceNotFoundException("The PET was not found.");
        jdbc.update("delete " + KEPT + " and id = :id", with(key, id));
        // The raised one is on screen now, so the one before it stays there only if that makes two.
        before.addValue("shown", Boolean.TRUE.equals(before.getValue("shown")) && room(key));
        jdbc.update("""
                insert into student_pet_kept (id, tenant_id, student_id, species, name, growth, hatched_at, fullness, sad, shown)
                values (:id, :t, :s, :species, :name, :growth, :hatchedAt, :fullness, :sad, :shown)
                """, before);
    }

    /** {@code id} null: the companion. Asking for what is already so changes nothing. */
    void show(MapSqlParameterSource key, String id, boolean shown) {
        jdbc.queryForList("select 1 " + PET + " for update", key);
        MapSqlParameterSource one = with(key, id).addValue("shown", shown);
        List<Boolean> now = jdbc.queryForList("select shown " + (id == null ? PET + " and hatched_at is not null and species is not null"
                : KEPT + " and id = :id"), one, Boolean.class);
        if (now.isEmpty()) throw new ResourceNotFoundException("The PET was not found.");
        if (now.getFirst() == shown) return;
        if (shown && !room(key)) throw new ConflictException("Two PETs are already shown.");
        jdbc.update(id == null ? "update student_pet set shown = :shown where tenant_id = :t and student_id = :s"
                : "update student_pet_kept set shown = :shown where tenant_id = :t and student_id = :s and id = :id", one);
    }

    /** Fewer than {@link PetEngine#PETS_SHOWN} on screen; the companion counts from its hatch. */
    private boolean room(MapSqlParameterSource key) {
        return jdbc.queryForObject("select (select count(*) " + PET + " and hatched_at is not null and shown) + (select count(*) " + KEPT
                + " and shown)", key, Integer.class) < PetEngine.PETS_SHOWN;
    }

    private static MapSqlParameterSource with(MapSqlParameterSource key, String id) {
        return new MapSqlParameterSource(key.getValues()).addValue("id", id);
    }
}
