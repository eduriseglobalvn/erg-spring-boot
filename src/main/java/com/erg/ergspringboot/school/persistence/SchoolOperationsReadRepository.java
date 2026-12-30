package com.erg.ergspringboot.school.persistence;

import com.erg.ergspringboot.school.persistence.SchoolOperationalProfile;
import com.erg.ergspringboot.school.persistence.projection.SchoolDirectoryRowProjection;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SchoolOperationsReadRepository extends JpaRepository<SchoolOperationalProfile, String> {

    /**
     * classCount / scheduledClassCount: the school's classes of its current year (all years when none is set) and how many
     * of them have a published timetable, from one grouped join rather than a subquery per school. The class year is free
     * text ("2026-2027" or "2026–2027"), so its dashes are unified and spaces dropped before comparing.
     */
    @Query(value = """
            SELECT eu.id AS id, eu.name AS name, eu.slug AS slug,
                   profile.school_type AS "schoolType", profile.onboarding_status AS status,
                   profile.district AS district, year.start_year AS "academicYearStart",
                   year.end_year AS "academicYearEnd",
                   coalesce(classes.class_count, 0) AS "classCount",
                   coalesce(classes.scheduled_count, 0) AS "scheduledClassCount",
                   (SELECT count(*) FROM lms_students student
                     WHERE student.tenant_id = :tenantId AND student.school_id = eu.id
                       AND lower(coalesce(student.status, '')) <> 'archived' AND NOT student.preview) AS "studentCount",
                   profile.version AS version
            FROM education_units eu
            JOIN school_operational_profiles profile
              ON profile.school_id = eu.id AND profile.tenant_id = :tenantId
            LEFT JOIN school_academic_years year ON year.id = profile.current_academic_year_id
            LEFT JOIN (
                SELECT class.school_id, count(*) AS class_count, count(scheduled.academic_class_id) AS scheduled_count
                FROM academic_classes class
                JOIN school_operational_profiles p ON p.school_id = class.school_id AND p.tenant_id = :tenantId
                LEFT JOIN school_academic_years y ON y.id = p.current_academic_year_id
                LEFT JOIN (SELECT DISTINCT e.academic_class_id FROM teaching_schedule_events e
                            WHERE e.tenant_id = :tenantId AND e.status = 'PUBLISHED') scheduled
                  ON scheduled.academic_class_id = class.id
                WHERE class.tenant_id = :tenantId AND lower(coalesce(class.status, '')) <> 'archived'
                  AND (y.id IS NULL OR translate(replace(coalesce(class.academic_year, ''), ' ', ''), '‐‑‒–—―−', '-------')
                                       = y.start_year || '-' || y.end_year)
                GROUP BY class.school_id
            ) classes ON classes.school_id = eu.id
            WHERE eu.tenant_id = :tenantId
              AND (:allScope = true OR eu.id IN (:schoolIds))
              AND (:search IS NULL OR lower(eu.name) LIKE concat('%', :search, '%')
                   OR lower(coalesce(eu.slug, '')) LIKE concat('%', :search, '%'))
              AND (:status IS NULL OR lower(profile.onboarding_status) = :status)
              AND (:schoolType IS NULL OR profile.school_type = :schoolType)
            ORDER BY eu.name ASC
            """, countQuery = """
            SELECT count(eu.id)
            FROM education_units eu
            JOIN school_operational_profiles profile
              ON profile.school_id = eu.id AND profile.tenant_id = :tenantId
            WHERE eu.tenant_id = :tenantId
              AND (:allScope = true OR eu.id IN (:schoolIds))
              AND (:search IS NULL OR lower(eu.name) LIKE concat('%', :search, '%')
                   OR lower(coalesce(eu.slug, '')) LIKE concat('%', :search, '%'))
              AND (:status IS NULL OR lower(profile.onboarding_status) = :status)
              AND (:schoolType IS NULL OR profile.school_type = :schoolType)
            """, nativeQuery = true)
    Page<SchoolDirectoryRowProjection> findDirectory(
            String tenantId,
            Collection<String> schoolIds,
            boolean allScope,
            String search,
            String status,
            String schoolType,
            Pageable pageable
    );

    /** [school id, students, students in a class that has a subject] per school, preview students left out. */
    @Query(value = """
            SELECT student.school_id, count(*),
                   count(*) FILTER (WHERE (student.school_id, student.academic_class_id) IN (
                       SELECT allocation.school_id, allocation.academic_class_id
                       FROM curriculum_class_subject_allocations allocation WHERE allocation.tenant_id = :tenantId))
            FROM lms_students student
            WHERE student.tenant_id = :tenantId AND student.school_id IN (:schoolIds) AND NOT student.preview
            GROUP BY student.school_id
            """, nativeQuery = true)
    List<Object[]> countStudentsBySchool(String tenantId, Collection<String> schoolIds);
}
