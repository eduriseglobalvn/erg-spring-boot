package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.curriculum.persistence.CurriculumClassSubjectAllocation;
import com.erg.ergspringboot.curriculum.persistence.CurriculumClassSubjectAllocationRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumProgram;
import com.erg.ergspringboot.curriculum.persistence.CurriculumProgramRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumProgramRow;
import com.erg.ergspringboot.curriculum.persistence.CurriculumProgramRowRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumTeachingPlanSettingRepository;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Reads the curriculum plan (PPCT start date) and the curriculum framework rows (KCT) for the class log. */
@Component
class CurriculumLookup {

    private final CurriculumTeachingPlanSettingRepository settings;
    private final CurriculumProgramRepository programs;
    private final CurriculumProgramRowRepository rows;
    private final CurriculumClassSubjectAllocationRepository allocations;
    private final JdbcTemplate jdbc;

    CurriculumLookup(CurriculumTeachingPlanSettingRepository settings, CurriculumProgramRepository programs,
                     CurriculumProgramRowRepository rows, CurriculumClassSubjectAllocationRepository allocations,
                     JdbcTemplate jdbc) {
        this.settings = settings;
        this.programs = programs;
        this.rows = rows;
        this.allocations = allocations;
        this.jdbc = jdbc;
    }

    /** "2026-2027" for a date in Sep 2026 - Aug 2027 (school years start in September). */
    static String academicYear(LocalDate date) {
        int start = date.getMonthValue() >= 9 ? date.getYear() : date.getYear() - 1;
        return start + "-" + (start + 1);
    }

    /** First day of the school year beginning in {@code startYear} as the school entered it, else 1 September. */
    private LocalDate yearStart(String tenantId, String schoolId, int startYear) {
        return jdbc.query("""
                select starts_on from school_academic_years
                where tenant_id = ? and school_id = ? and start_year = ? and starts_on is not null and status <> 'ARCHIVED'
                """, (rs, i) -> rs.getObject(1, LocalDate.class), tenantId, schoolId, startYear)
                .stream().findFirst().orElseGet(() -> LocalDate.of(startYear, 9, 1));
    }

    /** Memoises the lookups of one request; not shared between requests. */
    Scope scope(String tenantId) {
        return new Scope(tenantId);
    }

    final class Scope {
        private final String tenantId;
        private final Map<String, LocalDate> starts = new HashMap<>();
        private final Map<String, LocalDate> yearStarts = new HashMap<>();
        private final Map<String, TreeMap<Integer, CurriculumProgramRow>> framework = new HashMap<>();
        private final Map<String, TreeMap<Integer, CurriculumProgramRow>> allocated = new HashMap<>();
        private final Map<String, String> allocatedSubject = new HashMap<>();
        private final Map<String, Map<String, List<CurriculumClassSubjectAllocation>>> allocationsBySchool = new HashMap<>();

        private Scope(String tenantId) {
            this.tenantId = tenantId;
        }

        /**
         * Plan start date of (school, subject) for the school year of {@code date}: the plan's own date, else the first day of
         * the school year entered for the school (what the school weeks count from), else 1 September.
         */
        LocalDate planStart(String schoolId, String subjectId, LocalDate date) {
            String year = academicYear(date);
            return starts.computeIfAbsent(schoolId + '|' + subjectId + '|' + year, k ->
                    settings.findByTenantIdAndSchoolIdAndSubjectIdAndAcademicYear(tenantId, schoolId, subjectId, year)
                            .map(s -> s.getStartDate())
                            .orElseGet(() -> yearStarts.computeIfAbsent(schoolId + '|' + year,
                                    y -> yearStart(tenantId, schoolId, Integer.parseInt(year.substring(0, 4))))));
        }

        /**
         * KCT of a class slot: the slot's own (subject, level) program; when that is empty (a timetable subject that is not a
         * curriculum subject, or no level) the curriculum subjects allocated to the class ("Thêm môn vào trường") give the program
         * of the level they were allocated with.
         */
        TreeMap<Integer, CurriculumProgramRow> framework(String schoolId, String classId, String subjectId, String levelId, LocalDate date) {
            TreeMap<Integer, CurriculumProgramRow> own = framework(subjectId, levelId, date);
            if (!own.isEmpty()) return own;
            String year = academicYear(date);
            return allocated.computeIfAbsent(schoolId + '|' + classId + '|' + year, k -> {
                for (CurriculumClassSubjectAllocation a : allocationsOf(schoolId, year).getOrDefault(classId, List.of())) {
                    if (a.getLevelId() != null && !framework(a.getSubjectId(), a.getLevelId(), date).isEmpty()) {
                        allocatedSubject.put(k, a.getSubjectId());
                        return framework(a.getSubjectId(), a.getLevelId(), date);
                    }
                    // No level on the allocation: no KCT. Each level is its own KCT, so guessing one shows another level's lessons.
                }
                return new TreeMap<>();
            });
        }

        /** Allocations of a school and year grouped by class, in query order: loaded once per request, not once per class. */
        private Map<String, List<CurriculumClassSubjectAllocation>> allocationsOf(String schoolId, String year) {
            return allocationsBySchool.computeIfAbsent(schoolId + '|' + year, k -> allocations
                    .findByTenantIdAndSchoolIdAndAcademicYearOrderByAcademicClassIdAscSubjectIdAsc(tenantId, schoolId, year).stream()
                    .collect(java.util.stream.Collectors.groupingBy(CurriculumClassSubjectAllocation::getAcademicClassId,
                            java.util.LinkedHashMap::new, java.util.stream.Collectors.toList())));
        }

        /** The subject the slot is taught as: the allocated curriculum subject (e.g. IC3) when its KCT came from the allocation, else the slot's own. */
        String subjectFor(String schoolId, String classId, String subjectId, String levelId, LocalDate date) {
            if (!framework(subjectId, levelId, date).isEmpty()) return subjectId;
            framework(schoolId, classId, subjectId, levelId, date);
            return allocatedSubject.getOrDefault(schoolId + '|' + classId + '|' + academicYear(date), subjectId);
        }

        /** KCT rows of the program of (subject, level, school year of date) keyed by period; empty when none. */
        TreeMap<Integer, CurriculumProgramRow> framework(String subjectId, String levelId, LocalDate date) {
            if (levelId == null) return new TreeMap<>();
            return framework.computeIfAbsent(subjectId + '|' + levelId + '|' + academicYear(date), k -> {
                TreeMap<Integer, CurriculumProgramRow> byPeriod = new TreeMap<>();
                Optional<CurriculumProgram> program = programs.findByTenantIdAndSubjectIdAndLevelIdAndAcademicYear(
                        tenantId, subjectId, levelId, academicYear(date));
                program.ifPresent(p -> {
                    List<CurriculumProgramRow> found = rows.findByTenantIdAndProgramIdOrderBySortOrderAscPeriodAsc(tenantId, p.getId());
                    found.stream().filter(r -> "active".equals(r.getStatus())).forEach(r -> byPeriod.putIfAbsent(r.getPeriod(), r));
                });
                return byPeriod;
            });
        }
    }
}
