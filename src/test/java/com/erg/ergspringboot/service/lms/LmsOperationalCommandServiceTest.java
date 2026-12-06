package com.erg.ergspringboot.service.lms;

import com.erg.ergspringboot.lms.internal.core.LmsOperationalCommandService;
import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LmsOperationalCommandServiceTest {

    @Mock private ClassroomRepository classrooms;
    @Mock private StudentRepository students;
    @Mock private StudentEnrollmentRepository enrollments;
    @Mock private EducationUnitRepository schools;
    @Mock private UserActivityRepository activities;
    @Mock private com.erg.ergspringboot.users.persistence.UserRepository users;

    private LmsOperationalCommandService service;
    private final UserAccessContext access =
            new UserAccessContext("actor-1", "tenant-1", List.of("school-1"), List.of("*"), null, null);

    @BeforeEach
    void setUp() {
        service = new LmsOperationalCommandService(classrooms, students, enrollments, schools, activities, users);
    }

    @Test
    void createsClassOnlyInsideManagedTenantAndSchool() {
        when(schools.findByIdAndTenantId("school-1", "tenant-1")).thenReturn(Optional.of(school()));
        when(classrooms.existsByTenantIdAndSchoolIdAndNameIgnoreCaseAndAcademicYear(
                "tenant-1", "school-1", "10A", "2026")).thenReturn(false);
        when(classrooms.save(any(Classroom.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.createClass("school-1", new CreateClassRequest("10A", "10", "2026", null, "ACTIVE"), access);

        assertThat(result.tenantId()).isEqualTo("tenant-1");
        assertThat(result.schoolId()).isEqualTo("school-1");
        assertThat(result.version()).isZero();
        verify(classrooms).save(any(Classroom.class));
    }

    @Test
    void rejectsSchoolOutsideAuthenticatedScopeBeforePersistence() {
        UserAccessContext scoped = new UserAccessContext("actor-1", "tenant-1", List.of("school-1"), List.of(), null, null);

        assertThatThrownBy(() -> service.createClass(
                "school-2", new CreateClassRequest("10A", null, null, null, null), scoped))
                .isInstanceOf(ForbiddenException.class);
        verify(classrooms, never()).save(any());
        verify(schools, never()).findByIdAndTenantId(anyString(), anyString());
    }

    @Test
    void rejectsStaleClassVersionAndRequiresVersionOnUpdate() {
        Classroom classroom = classroom("class-1", 4L);
        when(classrooms.findByTenantIdAndId("tenant-1", "class-1")).thenReturn(Optional.of(classroom));

        assertThatThrownBy(() -> service.updateClass(
                "school-1", "class-1", new UpdateClassRequest(3L, null, null, null, null, null), access))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.updateClass(
                "school-1", "class-1", new UpdateClassRequest(null, null, null, null, null, null), access))
                .isInstanceOf(BadRequestException.class);
        verify(classrooms, never()).save(any());
    }

    @Test
    void archivingAnEmptyClassDeletesItAndOneWithStudentsOnlyArchivesIt() {
        Classroom empty = classroom("class-1", 4L);
        Classroom used = classroom("class-2", 2L);
        when(classrooms.findByTenantIdAndId("tenant-1", "class-1")).thenReturn(Optional.of(empty));
        when(classrooms.findByTenantIdAndId("tenant-1", "class-2")).thenReturn(Optional.of(used));
        when(students.existsByTenantIdAndAcademicClassId("tenant-1", "class-1")).thenReturn(false);
        when(students.existsByTenantIdAndAcademicClassId("tenant-1", "class-2")).thenReturn(true);
        when(classrooms.save(any(Classroom.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.archiveClass("school-1", "class-1", 4L, access);
        var archived = service.archiveClass("school-1", "class-2", 2L, access);

        verify(classrooms).delete(empty);
        verify(classrooms, never()).delete(used);
        assertThat(archived.status()).isEqualTo("ARCHIVED");
    }

    @Test
    void repeatedImportWithTheSameStudentCodesIsReplaySafe() {
        Student existing = student("student-1", "S-001", "Alice");
        when(schools.findByIdAndTenantId("school-1", "tenant-1")).thenReturn(Optional.of(school()));
        when(students.findFirstByTenantIdAndSchoolIdAndStudentCodeIgnoreCase("tenant-1", "school-1", "S-001"))
                .thenReturn(Optional.of(existing));

        var result = service.importStudents("school-1",
                new BulkStudentImportRequest(List.of(new CreateStudentRequest(
                        "S-001", "Alice", null, null, null, null, null, null, null, null,
                        null, null, null, null, null, "ENROLLED"))),
                "batch-1", access);

        assertThat(result.idempotencyKey()).isEqualTo("batch-1");
        assertThat(result.created()).isZero();
        assertThat(result.replayed()).isOne();
        assertThat(result.replayedStudentIds()).containsExactly("student-1");
        verify(students, never()).save(any());
    }

    @Test
    void enrollmentReplayUsesTenantScopedIdempotencyKey() {
        StudentEnrollment replay = new StudentEnrollment();
        replay.setId("enrollment-1");
        replay.setTenantId("tenant-1");
        replay.setSchoolId("school-1");
        replay.setStudentId("student-1");
        replay.setClassId("class-1");
        replay.setStatus("ENROLLED");
        replay.setIdempotencyKey("enroll-1");
        when(enrollments.findByTenantIdAndIdempotencyKey("tenant-1", "enroll-1"))
                .thenReturn(Optional.of(replay));

        var result = service.enroll(new EnrollStudentRequest("student-1", "class-1", "2026"), "enroll-1", access);

        assertThat(result.replayed()).isTrue();
        assertThat(result.id()).isEqualTo("enrollment-1");
        verify(enrollments, never()).save(any());
        verify(students, never()).save(any());
    }

    @Test
    void updateLinksStudentToExistingTenantLoginAccount() {
        Student student = student("student-1", "S-001", "Alice");
        student.setRecordVersion(2L);
        when(students.findByTenantIdAndId("tenant-1", "student-1")).thenReturn(Optional.of(student));
        when(users.findByIdAndTenantId("usr-1", "tenant-1"))
                .thenReturn(Optional.of(new com.erg.ergspringboot.users.persistence.User()));
        when(students.findFirstByTenantIdAndAuthUserId("tenant-1", "usr-1")).thenReturn(Optional.empty());
        when(students.save(any(Student.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.updateStudent("school-1", "student-1", new UpdateStudentRequest(
                2L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                "usr-1"), access);

        assertThat(result.authUserId()).isEqualTo("usr-1");
    }

    @Test
    void linkRejectsUnknownOrAlreadyLinkedLoginAccounts() {
        Student student = student("student-1", "S-001", "Alice");
        student.setRecordVersion(2L);
        when(students.findByTenantIdAndId("tenant-1", "student-1")).thenReturn(Optional.of(student));
        when(users.findByIdAndTenantId("usr-other-tenant", "tenant-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStudent("school-1", "student-1", new UpdateStudentRequest(
                2L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                "usr-other-tenant"), access)).isInstanceOf(BadRequestException.class);

        when(users.findByIdAndTenantId("usr-2", "tenant-1"))
                .thenReturn(Optional.of(new com.erg.ergspringboot.users.persistence.User()));
        when(students.findFirstByTenantIdAndAuthUserId("tenant-1", "usr-2"))
                .thenReturn(Optional.of(student("student-2", "S-002", "Bob")));
        assertThatThrownBy(() -> service.updateStudent("school-1", "student-1", new UpdateStudentRequest(
                2L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                "usr-2"), access)).isInstanceOf(ConflictException.class);
        verify(students, never()).save(any());
    }

    private EducationUnit school() {
        EducationUnit value = new EducationUnit();
        value.setId("school-1");
        value.setTenantId("tenant-1");
        return value;
    }

    private Classroom classroom(String id, long version) {
        Classroom value = new Classroom();
        value.setId(id);
        value.setTenantId("tenant-1");
        value.setSchoolId("school-1");
        value.setName("10A");
        value.setRecordVersion(version);
        return value;
    }

    private Student student(String id, String code, String name) {
        Student value = new Student();
        value.setId(id);
        value.setTenantId("tenant-1");
        value.setSchoolId("school-1");
        value.setStudentCode(code);
        value.setFullName(name);
        return value;
    }
}
