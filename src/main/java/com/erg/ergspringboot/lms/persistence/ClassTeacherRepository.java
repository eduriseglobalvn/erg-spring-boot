package com.erg.ergspringboot.lms.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassTeacherRepository extends JpaRepository<ClassTeacher, String> {

    List<ClassTeacher> findByTenantId(String tenantId);

    List<ClassTeacher> findByTenantIdAndAcademicClassIdIn(String tenantId, Collection<String> academicClassIds);
}
