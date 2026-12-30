package com.erg.ergspringboot.school;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.calendar.TeachingScheduleITBase;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolOperationsWorkspace;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolOverview;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** One read of every school (erg-system#657) says what the per-school reads say, and only for the caller's schools. */
class SchoolOverviewsIT extends TeachingScheduleITBase {

    @Autowired SchoolQueryOperations queries;

    @Test
    void theOverviewMatchesTheReadOfEachSchoolWithinTheScope() {
        String tenant = id();
        String first = open(tenant, "THCS Nguyen Du");
        String second = open(tenant, "THCS Tran Phu");
        String taught = classroom(tenant, first, "6A6");
        String empty = classroom(tenant, first, "7A1");
        String closed = classroom(tenant, second, "9B");
        write("update academic_classes set status = 'archived' where id = ?", closed);
        write("insert into curriculum_class_subject_allocations (id, tenant_id, school_id, academic_year, academic_class_id, subject_id,"
                + " created_at, updated_at) values (?, ?, ?, '2026-2027', ?, ?, now(), now())", id(), tenant, first, taught, subject(tenant, "Tin hoc"));
        student(tenant, first, taught);
        student(tenant, first, taught);
        student(tenant, first, empty);
        student(tenant, first, null);

        List<SchoolOverview> all = queries.overviews(tenant, List.of(), true);

        assertThat(all).extracting(SchoolOverview::id).containsExactlyInAnyOrder(first, second);
        for (SchoolOverview one : all) {
            SchoolOperationsWorkspace detail = queries.operations(tenant, one.id(), true, true, true, true, Set.of("classes", "grades"));
            assertThat(one.studentCount()).isEqualTo(detail.summary().students().total());
            assertThat(one.assignedStudentCount()).isEqualTo(detail.summary().students().assigned());
            assertThat(one.grades()).isEqualTo(detail.grades().stream().map(g -> g.gradeCode()).toList());
            assertThat(one.classes().stream().map(c -> c.id() + c.grade() + c.homeroomTeacher()).toList())
                    .isEqualTo(detail.classes().stream().filter(c -> !"archived".equalsIgnoreCase(c.status()))
                            .map(c -> c.id() + c.grade() + c.homeroomTeacher()).toList());
        }
        SchoolOverview nguyenDu = all.stream().filter(s -> s.id().equals(first)).findFirst().orElseThrow();
        assertThat(nguyenDu.studentCount()).isEqualTo(4);
        assertThat(nguyenDu.assignedStudentCount()).isEqualTo(2);
        assertThat(nguyenDu.grades()).containsExactly("6", "7");

        assertThat(queries.overviews(tenant, List.of(second), false)).extracting(SchoolOverview::id).containsExactly(second);
        assertThat(queries.overviews(tenant, List.of(), false)).isEmpty();
        assertThat(queries.overviews(id(), List.of(first), true)).isEmpty();
    }

    /** A school with its profile, current year and two grades. */
    private String open(String tenant, String name) {
        String school = school(tenant, name);
        String year = id();
        write("insert into school_academic_years (id, tenant_id, school_id, start_year, end_year, status) values (?, ?, ?, 2026, 2027, 'CURRENT')",
                year, tenant, school);
        write("insert into school_operational_profiles (school_id, tenant_id, school_type, onboarding_status, current_academic_year_id)"
                + " values (?, ?, 'SECONDARY', 'ACTIVE', ?)", school, tenant, year);
        for (int grade : new int[] {7, 6}) {
            write("insert into school_grades (id, tenant_id, school_id, academic_year_id, grade_code, label, sort_order) values (?, ?, ?, ?, ?, ?, ?)",
                    id(), tenant, school, year, String.valueOf(grade), "Khoi " + grade, grade);
        }
        return school;
    }

    private void student(String tenant, String school, String classId) {
        write("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, full_name)"
                + " values (?, now(), now(), ?, ?, ?, 'Nguyen Van Minh')", id().substring(0, 24), tenant, school, classId);
    }
}
