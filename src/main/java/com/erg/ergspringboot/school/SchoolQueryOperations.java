package com.erg.ergspringboot.school;

import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolDirectoryWorkspace;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolOperationsWorkspace;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolOverview;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolStudentPage;
import com.erg.ergspringboot.platform.security.ErgAuthProperties;
import com.erg.ergspringboot.school.internal.read.SchoolOperationsReadService;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Public read boundary for school directory and operational projections. */
@Service
public class SchoolQueryOperations {
    private final SchoolOperationsReadService reads;
    private final ErgAuthProperties authProperties;

    public SchoolQueryOperations(SchoolOperationsReadService reads, ErgAuthProperties authProperties) {
        this.reads = reads;
        this.authProperties = authProperties;
    }

    public SchoolDirectoryWorkspace directory(
            String tenantId, Collection<String> schoolIds, boolean allScope,
            String search, String status, String schoolType, Integer page, Integer size
    ) {
        return reads.directory(tenantId, schoolIds, allScope, search, status, schoolType, page, size);
    }

    /** Class list and student counts of every school in scope, in one read. */
    public List<SchoolOverview> overviews(String tenantId, Collection<String> schoolIds, boolean allScope) {
        return reads.overviews(tenantId, schoolIds, allScope);
    }

    public SchoolOperationsWorkspace operations(
            String tenantId, String schoolId,
            boolean canCreate, boolean canUpdate, boolean canArchive, boolean canManageClasses,
            Set<String> selectedFields
    ) {
        return reads.operations(tenantId, schoolId, canCreate, canUpdate, canArchive, canManageClasses,
                selectedFields);
    }

    public SchoolStudentPage students(
            String tenantId, String schoolId, String search, String grade, String className, String status,
            Integer page, Integer size, boolean canManageStudents
    ) {
        SchoolStudentPage result = reads.students(tenantId, schoolId, search, grade, className, status, page, size);
        // Every student account starts on, and is reset to, this one password; only student managers may read it.
        return canManageStudents ? result.withStudentDefaultPassword(authProperties.getStudentDefaultPassword()) : result;
    }
}
