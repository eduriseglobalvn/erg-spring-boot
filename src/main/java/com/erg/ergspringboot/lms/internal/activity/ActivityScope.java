package com.erg.ergspringboot.lms.internal.activity;

import com.erg.ergspringboot.platform.security.UserAccessContext;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/**
 * What a caller may see of the home activity rollups: the same rule as {@code LmsAssignmentAccessPolicy.ensureClassScope}
 * (a class named in the scope, or every class of a managed school), narrowed by the optional school filter.
 * {@link #covers} and {@link #SQL} must stay the same rule: the first filters realtime frames, the second the read.
 */
record ActivityScope(String tenantId, boolean allClasses, boolean allUnits, List<String> classIds, List<String> unitIds,
                     String schoolId) {

    /** Appended to a query over a rollup table that already filters {@code tenant_id = :tenant}. */
    static final String SQL = """
             and ((:allClasses and (:allUnits or school_id in (:units))) or class_id in (:classes))
             and (cast(:school as varchar) is null or school_id = :school)
            """;

    static ActivityScope of(UserAccessContext access, String schoolId) {
        List<String> classes = access.managedClassIds();
        List<String> units = access.managedEducationUnitIds();
        return new ActivityScope(access.tenantId(), classes.contains("*"), units.contains("*"), classes, units,
                schoolId == null || schoolId.isBlank() ? null : schoolId.trim());
    }

    boolean covers(String tenant, String school, String classId) {
        if (!tenantId.equals(tenant)) return false;
        if (schoolId != null && !schoolId.equals(school)) return false;
        return (allClasses && (allUnits || unitIds.contains(school))) || classIds.contains(classId);
    }

    MapSqlParameterSource params() {
        return new MapSqlParameterSource("tenant", tenantId)
                .addValue("allClasses", allClasses).addValue("allUnits", allUnits)
                // An empty list would render "in ()"; no id is ever the empty string.
                .addValue("units", unitIds.isEmpty() ? List.of("") : unitIds)
                .addValue("classes", classIds.isEmpty() ? List.of("") : classIds)
                .addValue("school", schoolId);
    }
}
