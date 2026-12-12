package com.erg.ergspringboot.lms;

import java.util.Optional;

/**
 * Public read port answering "which class and school is this login enrolled in", for modules that
 * scope a decision by a learner's placement. Uncached: every call reads the current student row.
 */
public interface LmsStudentScopeLookup {

    record StudentScope(String academicClassId, String schoolId) {}

    Optional<StudentScope> findByAuthUser(String tenantId, String authUserId);
}
