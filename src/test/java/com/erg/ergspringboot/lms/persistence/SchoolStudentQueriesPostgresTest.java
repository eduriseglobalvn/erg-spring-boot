package com.erg.ergspringboot.lms.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

/** The school student page and counts run in SQL so a school of any size is never loaded whole; check them on Postgres. */
@ActiveProfiles("test")
@SpringBootTest
@Transactional
@EnabledIf("postgresFixtureAvailable")
class SchoolStudentQueriesPostgresTest {
    private static final List<String> SCORED = List.of("submitted", "graded", "completed");

    static boolean postgresFixtureAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private StudentRepository students;
    @Autowired private AssignmentRecipientProgressRepository progress;
    @Autowired private AssignmentProgressCountRepository counts;
    @Autowired private ClassroomRepository classrooms;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name)"
                + " values ('qs', now(), now(), 'qt', 'Q School'), ('other', now(), now(), 'qt', 'Other School')");
        jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, grade)"
                + " values ('qc-6a', now(), now(), 'qt', 'qs', '6A', '6'), ('qc-7a', now(), now(), 'qt', 'qs', '7A', '7')");
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id,"
                + " student_code, full_name, parent_phone, status, metrics) values"
                + " ('qs-1', now(), now(), 'qt', 'qs', 'qc-6a', 'HS1', 'An Nguyen', '0901', 'ACTIVE', '{\"averageScore\": 8}'),"
                + " ('qs-2', now(), now(), 'qt', 'qs', 'qc-6a', null, 'Binh Tran', null, 'AT_RISK', '{\"averageScore\": 6}'),"
                + " ('qs-3', now(), now(), 'qt', 'qs', 'qc-7a', 'HS3', 'Chi Le', null, 'GRADUATED', null),"
                + " ('qs-4', now(), now(), 'qt', 'qs', null, 'HS4', 'Dung Pham', null, null, '{}'),"
                + " ('qs-x', now(), now(), 'qt', 'other', 'qc-6a', 'HSX', 'An Other', null, 'ACTIVE', null)");
    }

    @Test
    void pagesAndFiltersInSql() {
        var all = students.findSchoolStudents("qt", "qs", null, null, null, null, List.of("qc-6a"), PageRequest.of(0, 2));
        assertThat(all.getTotalElements()).isEqualTo(4);
        assertThat(all.getContent()).extracting(Student::getId).containsExactly("qs-1", "qs-2"); // qs-3 and qs-4 left school: last page

        assertThat(students.findSchoolStudents("qt", "qs", "%an%", null, null, null, List.of("qc-6a"), PageRequest.of(0, 10)).getContent())
                .extracting(Student::getId).containsExactly("qs-1", "qs-2"); // "An Nguyen", "Binh Tran"
        assertThat(students.findSchoolStudents("qt", "qs", null, "6", "6A", "studying", List.of("qc-6a"), PageRequest.of(0, 10)).getContent())
                .extracting(Student::getId).containsExactly("qs-1");
        assertThat(students.findSchoolStudents("qt", "qs", null, null, null, "inactive", List.of("qc-6a"), PageRequest.of(0, 10)).getContent())
                .extracting(Student::getId).containsExactly("qs-3", "qs-4");
        // unplaced: no class (qs-4) or a class with no subject (qs-3 in 7A); only 6A has subjects here
        assertThat(students.findSchoolStudents("qt", "qs", null, null, null, "unplaced", List.of("qc-6a"), PageRequest.of(0, 10)).getContent())
                .extracting(Student::getId).containsExactly("qs-3", "qs-4");
    }

    @Test
    void pagesInVietnameseGivenNameOrder() {
        jdbc.update("insert into education_units (id, created_at, updated_at, tenant_id, name)"
                + " values ('vs', now(), now(), 'qt', 'V School')");
        jdbc.update("insert into academic_classes (id, created_at, updated_at, tenant_id, school_id, name, grade)"
                + " values ('vc', now(), now(), 'qt', 'vs', '8A', '8')");
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id,"
                + " student_code, full_name) values"
                + " ('v-1', now(), now(), 'qt', 'vs', 'vc', 'V1', 'Trần Thị Bình'),"
                + " ('v-2', now(), now(), 'qt', 'vs', 'vc', 'V2', 'Phạm Ánh'),"
                + " ('v-3', now(), now(), 'qt', 'vs', 'vc', 'V3', 'Nguyễn Văn An'),"
                + " ('v-4', now(), now(), 'qt', 'vs', 'vc', 'V4', 'Lê Văn Bình'),"
                + " ('v-5', now(), now(), 'qt', 'vs', 'vc', 'V5', 'Đỗ Anh')");
        // An < Anh = Ánh (accents ignored; family breaks the tie, Đỗ < Phạm) < Bình (Lê < Trần)
        assertThat(students.findSchoolStudents("qt", "vs", null, null, null, null, List.of("qc-6a"), PageRequest.of(0, 2)).getContent())
                .extracting(Student::getId).containsExactly("v-3", "v-5");
        assertThat(students.findSchoolStudents("qt", "vs", null, null, null, null, List.of("qc-6a"), PageRequest.of(0, 10)).getContent())
                .extracting(Student::getId).containsExactly("v-3", "v-5", "v-2", "v-4", "v-1");
        assertThat(students.findClassRoster("qt", "vc", null, PageRequest.of(0, 2)).getContent())
                .extracting(row -> row.id()).containsExactly("v-3", "v-5");
        assertThat(students.findClassRoster("qt", "vc", null, PageRequest.of(1, 2)).getContent())
                .extracting(row -> row.id()).containsExactly("v-2", "v-4");
    }

    @Test
    void suspendedStudentsAndThoseWhoLeftAreTwoGroupsAndLeftComesLast() {
        jdbc.update("update lms_students set status = 'ARCHIVED' where id = 'qs-1'");
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, full_name, status)"
                + " values ('qs-6', now(), now(), 'qt', 'qs', 'qc-6a', 'Van Zung', 'INACTIVE')");

        assertThat(schoolStudents("left")).contains("qs-1").doesNotContain("qs-6");
        assertThat(schoolStudents("inactive")).contains("qs-6").doesNotContain("qs-1");
        assertThat(schoolStudents(null)).endsWith("qs-6", "qs-1");
    }

    private List<String> schoolStudents(String status) {
        return students.findSchoolStudents("qt", "qs", null, null, null, status, List.of("qc-6a"), PageRequest.of(0, 20))
                .map(Student::getId).getContent();
    }

    @Test
    void aSuspendedStudentClosesTheAdminListAndLeavesTheTeachersLists() {
        jdbc.update("update lms_students set status = 'INACTIVE' where id = 'qs-1'");
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, full_name, status)"
                + " values ('qs-5', now(), now(), 'qt', 'qs', 'qc-6a', 'Van Zung', 'ACTIVE')");

        assertThat(students.findSchoolStudents("qt", "qs", null, null, "6A", null, List.of("qc-6a"), PageRequest.of(0, 10)).getContent())
                .extracting(Student::getId).containsExactly("qs-2", "qs-5", "qs-1");
        assertThat(students.findClassRoster("qt", "qc-6a", null, PageRequest.of(0, 10)).getContent())
                .extracting(row -> row.id()).contains("qs-2", "qs-5").doesNotContain("qs-1");
        assertThat(students.findClassRoster("qt", "qc-6a", "active", PageRequest.of(0, 10)).getContent())
                .extracting(row -> row.id()).contains("qs-5").doesNotContain("qs-1");

        jdbc.update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, kind) values"
                + " ('as-s', now(), now(), 'qt', 'qc-6a', 'training')");
        long expected = jdbc.queryForObject("select count(*) from lms_students where academic_class_id = 'qc-6a' and tenant_id = 'qt'"
                + " and coalesce(status, '') <> 'INACTIVE' and not preview", Long.class);
        assertThat(progress.recipientsFromRoster("qt", "as-s", PageRequest.of(0, 10)).getContent())
                .extracting(row -> row.studentId()).hasSize((int) expected).doesNotContain("qs-1");
        assertThat(counts.countClassRosterRecipients("qt", List.of("as-s")).getFirst()).extracting("total").isEqualTo(expected);
        assertThat(classrooms.findClassWorkspace("qt", "qc-6a", null).orElseThrow().studentCount()).isEqualTo(expected);
    }

    @Test
    void countsWithoutLoadingStudents() {
        var stats = students.summarizeSchoolStudents("qt", "qs", null, null, null, null, List.of("qc-6a"));
        assertThat(List.of(stats.total(), stats.atRisk(), stats.studying(), stats.profileComplete(), stats.assigned()))
                .containsExactly(4L, 1L, 1L, 2L, 2L);
        var none = students.summarizeSchoolStudents("qt", "qs", null, "9", null, "at-risk", List.of("__none__"));
        assertThat(List.of(none.total(), none.atRisk(), none.assigned())).containsExactly(0L, 0L, 0L);

        assertThat(students.countSchoolStudentsByClass("qt", "qs"))
                .extracting(row -> row[0] + "=" + ((Number) row[1]).longValue())
                .containsExactlyInAnyOrder("qc-6a=2", "qc-7a=1");
    }

    @Test
    void averagesTheCountedScoreOfEachStudentAndAssignment() {
        jdbc.update("insert into lms_students (id, created_at, updated_at, tenant_id, school_id, academic_class_id, full_name, preview)"
                + " values ('qs-p', now(), now(), 'qt', 'qs', 'qc-6a', 'Hoc sinh thu', true)");
        jdbc.update("insert into lms_assignments (id, created_at, updated_at, tenant_id, academic_class_id, kind) values"
                + " ('as-train', now(), now(), 'qt', 'qc-6a', 'training'), ('as-test', now(), now(), 'qt', 'qc-6a', 'testing')");
        jdbc.update("insert into lms_attempts (id, tenant_id, assignment_id, student_id, status, score, max_score, percent, submitted_at)"
                + " values"
                // Luyện tập counts the highest: 90, not the later 40
                + " ('at-1', 'qt', 'as-train', 'qs-1', 'graded', null, null, 90, now() - interval '2 days'),"
                + " ('at-2', 'qt', 'as-train', 'qs-1', 'graded', null, null, 40, now() - interval '1 day'),"
                // Kiểm tra counts the latest: 50, not the earlier 100
                + " ('at-3', 'qt', 'as-test', 'qs-1', 'graded', null, null, 100, now() - interval '2 days'),"
                + " ('at-4', 'qt', 'as-test', 'qs-1', 'graded', null, null, 50, now() - interval '1 day'),"
                // no stored percent: 700/1000 = 70; the 100 awaiting grading is left out
                + " ('at-5', 'qt', 'as-train', 'qs-2', 'submitted', 700, 1000, null, now()),"
                + " ('at-6', 'qt', 'as-train', 'qs-2', 'needs_review', null, null, 100, now()),"
                // never counted: preview student, unfinished attempt, another school
                + " ('at-7', 'qt', 'as-train', 'qs-p', 'graded', null, null, 100, now()),"
                + " ('at-8', 'qt', 'as-train', 'qs-3', 'in_progress', null, null, 100, null),"
                + " ('at-9', 'qt', 'as-train', 'qs-x', 'graded', null, null, 100, now())");

        Object[] score = students.scoreSchoolStudents("qt", "qs", SCORED).getFirst();
        assertThat(((Number) score[0]).longValue()).isEqualTo(2);
        assertThat(((Number) score[1]).doubleValue()).isEqualTo(700.0); // (90 + 50 + 70) / 3 × 10

        assertThat(students.averageStudentScores("qt", List.of("qs-1", "qs-2", "qs-3")))
                .extracting(row -> row[0], row -> ((Number) row[1]).doubleValue())
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("qs-1", 700.0), org.assertj.core.groups.Tuple.tuple("qs-2", 700.0));

        Object[] none = students.scoreSchoolStudents("qt", "no-such-school", SCORED).getFirst();
        assertThat(((Number) none[0]).longValue()).isZero();
        assertThat(none[1]).isNull();
    }
}
