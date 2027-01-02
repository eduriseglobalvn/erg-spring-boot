package com.erg.ergspringboot.elearning.internal.engagement;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetRosterEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetRosterSpeciesResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetRosterStudentResponse;
import com.erg.ergspringboot.elearning.internal.engagement.ClassLeaderboardService.Manager;
import com.erg.ergspringboot.exception.ForbiddenException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which PET each student has hatched and how warm their eggs are, for teachers (their classes) and admins (every class). */
@Service
public class PetRosterService {

    /** The active students of :classIds; one enrolled in two classes is in both. Test students (preview) are left out. */
    private static final String MEMBERS = """
            with member as (
                select s.id, s.full_name, s.academic_class_id as class_id from lms_students s
                where s.tenant_id = :tenantId and not s.preview and (s.status is null or lower(s.status) in ('active', 'enrolled'))
                  and s.academic_class_id in (:classIds)
                union
                select s.id, s.full_name, e.class_id from lms_student_enrollments e
                join lms_students s on s.tenant_id = e.tenant_id and s.id = e.student_id
                where e.tenant_id = :tenantId and e.class_id in (:classIds) and upper(e.status) = 'ENROLLED'
                  and not s.preview and (s.status is null or lower(s.status) in ('active', 'enrolled'))
            )
            """;

    /** One row per student, class and species. */
    private static final String ROSTER = MEMBERS + """
            select m.id, m.full_name, m.class_id, p.species as companion, r.species as resting, c.species, c.first_at
            from member m
            left join student_pet p on p.tenant_id = :tenantId and p.student_id = m.id
            left join lateral (select k.species from student_pet_kept k where k.tenant_id = :tenantId and k.student_id = m.id
                               order by k.shown desc, k.hatched_at, k.id limit 1) r on true
            left join student_pet_species c on c.tenant_id = :tenantId and c.student_id = m.id
            where :everyone or c.species is not null
            order by m.class_id, m.full_name, m.id, c.first_at, c.species
            """;

    private final ClassLeaderboardService classes;
    private final NamedParameterJdbcTemplate jdbc;

    public PetRosterService(ClassLeaderboardService classes, JdbcTemplate jdbc) {
        this.classes = classes;
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /** With {@code classId}: every member of that class. Without: only students who own a PET, in every class the manager may see. */
    @Transactional(readOnly = true)
    public List<PetRosterStudentResponse> roster(Manager manager, String classId) {
        boolean oneClass = classId != null && !classId.isBlank();
        List<String> ids = classes.classes(manager).stream().map(row -> row.id())
                .filter(id -> !oneClass || id.equals(classId.trim())).toList();
        if (ids.isEmpty()) {
            if (oneClass) throw new ForbiddenException("The class is outside the manager's scope.");
            return List.of();
        }
        Map<String, List<PetRosterEggResponse>> eggs = new HashMap<>();
        Map<String, String> warmed = new HashMap<>();
        readEggs(Map.of("tenantId", manager.tenantId(), "classIds", ids), eggs, warmed);
        Map<List<String>, PetRosterStudentResponse> students = new LinkedHashMap<>();
        jdbc.query(ROSTER, Map.of("tenantId", manager.tenantId(), "classIds", ids, "everyone", oneClass), rs -> {
            String studentId = rs.getString("id");
            String memberClass = rs.getString("class_id");
            PetRosterStudentResponse student = students.get(List.of(studentId, memberClass));
            if (student == null) {
                student = new PetRosterStudentResponse(studentId, rs.getString("full_name"), memberClass, rs.getString("companion"),
                        rs.getString("resting"), new ArrayList<>(), eggs.getOrDefault(studentId, List.of()), warmed.get(studentId));
                students.put(List.of(studentId, memberClass), student);
            }
            String species = rs.getString("species");
            if (species != null) {
                student.species().add(new PetRosterSpeciesResponse(species, rs.getTimestamp("first_at").toInstant().toString()));
            }
        });
        return List.copyOf(students.values());
    }

    /** Fills each student's eggs still to hatch (the first egg, then the bought ones) and when an egg last got warmer. */
    private void readEggs(Map<String, Object> params, Map<String, List<PetRosterEggResponse>> eggs, Map<String, String> warmed) {
        jdbc.query(MEMBERS + """
                select p.student_id, p.egg_rarity, p.warmth from student_pet p
                where p.tenant_id = :tenantId and p.hatched_at is null and p.student_id in (select id from member)
                """, params, rs -> {
            eggs.computeIfAbsent(rs.getString("student_id"), id -> new ArrayList<>()).add(new PetRosterEggResponse(
                    rs.getString("egg_rarity"), rs.getInt("warmth"), PetEngine.need(rs.getString("egg_rarity")), true));
        });
        jdbc.query(MEMBERS + """
                select e.* from student_pet_egg e
                where e.tenant_id = :tenantId and e.student_id in (select id from member) order by e.incubating desc, e.warmth desc, e.id
                """, params, rs -> {
            PetEggResponse egg = PetEggs.shown(rs);
            eggs.computeIfAbsent(rs.getString("student_id"), id -> new ArrayList<>())
                    .add(new PetRosterEggResponse(egg.rarity(), egg.warmth(), egg.need(), egg.incubating()));
        });
        jdbc.query(MEMBERS + """
                select l.student_id, max(l.at) as at from student_pet_ledger l
                where l.tenant_id = :tenantId and l.warmth_delta > 0 and l.student_id in (select id from member) group by l.student_id
                """, params, rs -> {
            warmed.put(rs.getString("student_id"), rs.getTimestamp("at").toInstant().toString());
        });
    }
}
