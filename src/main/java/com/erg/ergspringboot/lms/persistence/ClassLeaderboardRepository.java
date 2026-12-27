package com.erg.ergspringboot.lms.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The class a student sees on their dashboard: its name, its school, and whether it shows the "Thi đua" board to its students
 * (the board itself is read by ClassLeaderboardService).
 */
public interface ClassLeaderboardRepository extends Repository<Classroom, String> {

    @Query("""
            select classroom.leaderboardEnabled from Classroom classroom
            where classroom.tenantId = :tenantId and classroom.id = :academicClassId
            """)
    Optional<Boolean> findLeaderboardEnabled(String tenantId, String academicClassId);

    @Query(nativeQuery = true, value = """
            select c.name as "className", u.name as "schoolName", c.leaderboard_enabled as "leaderboardEnabled"
            from academic_classes c left join education_units u on u.id = c.school_id and u.tenant_id = c.tenant_id
            where c.tenant_id = :tenantId and c.id = :academicClassId
            """)
    Optional<ClassCard> findClassCard(String tenantId, String academicClassId);

    interface ClassCard {
        String getClassName();

        String getSchoolName();

        boolean getLeaderboardEnabled();
    }
}
