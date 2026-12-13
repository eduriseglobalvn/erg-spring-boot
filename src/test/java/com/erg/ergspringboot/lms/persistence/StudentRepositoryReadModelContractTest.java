package com.erg.ergspringboot.lms.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

class StudentRepositoryReadModelContractTest {

    @Test
    void classRosterUsesProjectionWithTenantClassAndStatusBounds() throws Exception {
        Method method = StudentRepository.class.getMethod(
                "findClassRoster",
                String.class,
                String.class,
                String.class,
                Pageable.class
        );
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(method.getGenericReturnType().getTypeName())
                .contains("org.springframework.data.domain.Page")
                .contains("StudentRosterProjection");
        assertThat(query.value())
                .contains("StudentRosterProjection")
                .contains("student.tenantId = :tenantId")
                .contains("student.academicClassId = :academicClassId")
                .contains("lower(student.status) = :status")
                .contains("order by " + StudentRepository.GIVEN_NAME_ORDER + ", student.studentCode asc")
                .doesNotContain("select student")
                .doesNotContain("join fetch")
                .doesNotContain("student.attempts")
                .doesNotContain("student.assignments");
        assertThat(query.countQuery())
                .contains("count(student.id)")
                .contains("student.tenantId = :tenantId")
                .contains("student.academicClassId = :academicClassId")
                .contains("student.preview = false");
        assertThat(query.value()).contains("student.preview = false");
    }

    @Test
    void staffListsAndCountsSkipTheHiddenTestStudent() throws Exception {
        for (Method method : StudentRepository.class.getDeclaredMethods()) {
            String name = method.getName();
            boolean staffFacing = name.startsWith("findAudienceStudents") || name.equals("findSchoolStudents")
                    || name.equals("summarizeSchoolStudents") || name.equals("countSchoolStudentsByClass")
                    || name.equals("findTeacherOverdueStudents") || name.equals("summarizeClassWorkspaceRisks");
            if (!staffFacing || method.isDefault()) {
                continue;
            }
            Query query = method.getAnnotation(Query.class);
            assertThat(query).as(name).isNotNull();
            assertThat(query.value()).as(name).contains("student.preview = false");
        }
    }

    @Test
    void classRiskSummaryUsesAggregateProjectionWithTenantClassBounds() throws Exception {
        Method method = StudentRepository.class.getMethod(
                "summarizeClassWorkspaceRisks",
                String.class,
                String.class,
                double.class,
                java.util.Collection.class
        );
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(query.value())
                .contains("ClassRiskSummaryProjection")
                .contains("count(distinct case when overdueAssignment.id is not null")
                .contains("count(distinct case when lowScoreAttempt.id is not null")
                .contains("student.tenantId = :tenantId")
                .contains("student.academicClassId = :academicClassId")
                .contains("lowScoreAttempt.percent < :lowScoreThreshold")
                .doesNotContain("select student")
                .doesNotContain("join fetch")
                .doesNotContain("answers")
                .doesNotContain("events")
                .doesNotContain("client");
    }

    @Test
    void teacherHomeworkOverdueStudentsUsePageProjectionAndAntiJoin() throws Exception {
        Method method = StudentRepository.class.getMethod(
                "findTeacherOverdueStudents",
                String.class,
                String.class,
                Pageable.class,
                java.util.Collection.class
        );
        Query query = method.getAnnotation(Query.class);

        assertThat(query).isNotNull();
        assertThat(method.getGenericReturnType().getTypeName())
                .contains("org.springframework.data.domain.Page")
                .contains("OverdueStudentProjection");
        assertThat(query.value())
                .contains("OverdueStudentProjection")
                .contains("assignment.assignedBy = :teacherId")
                .contains("assignment.tenantId = :tenantId")
                .contains("assignment.dueAt < CURRENT_TIMESTAMP")
                .contains("completedAttempt.id is null")
                .contains("upper(assignment.recipientMode) = 'CLASS'")
                .doesNotContain("select student")
                .doesNotContain("select assignment")
                .doesNotContain("join fetch")
                .doesNotContain("answers")
                .doesNotContain("events")
                .doesNotContain("client")
                .doesNotContain("teacherNote");
        assertThat(query.countQuery())
                .contains("count(student.id)")
                .contains("assignment.assignedBy = :teacherId")
                .contains("completedAttempt.id is null")
                .doesNotContain("OverdueStudentProjection")
                .doesNotContain("join fetch");
    }
}
