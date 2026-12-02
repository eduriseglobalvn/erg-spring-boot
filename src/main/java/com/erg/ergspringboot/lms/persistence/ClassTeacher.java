package com.erg.ergspringboot.lms.persistence;

import com.erg.ergspringboot.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** A teacher put in charge of a class by a school manager; a class may have several, none need be the homeroom teacher. */
@Entity
@Table(name = "class_teachers")
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
public class ClassTeacher extends BaseEntity {

    @Column(name = "tenant_id", length = 64, nullable = false)
    private String tenantId;

    @Column(name = "academic_class_id", length = 36, nullable = false)
    private String academicClassId;

    @Column(name = "teacher_user_id", length = 36, nullable = false)
    private String teacherUserId;

    public ClassTeacher(String tenantId, String academicClassId, String teacherUserId) {
        this.tenantId = tenantId;
        this.academicClassId = academicClassId;
        this.teacherUserId = teacherUserId;
    }
}
