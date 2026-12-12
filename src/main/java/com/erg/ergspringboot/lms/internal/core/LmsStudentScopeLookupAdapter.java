package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.lms.LmsStudentScopeLookup;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class LmsStudentScopeLookupAdapter implements LmsStudentScopeLookup {

    private final StudentRepository students;

    LmsStudentScopeLookupAdapter(StudentRepository students) {
        this.students = students;
    }

    @Override
    public Optional<StudentScope> findByAuthUser(String tenantId, String authUserId) {
        return students.findFirstByTenantIdAndAuthUserId(tenantId, authUserId)
                .map(student -> new StudentScope(student.getAcademicClassId(), student.getSchoolId()));
    }
}
