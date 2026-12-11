package com.erg.ergspringboot.lms.internal.core;

import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.CreateStudentRequest;
import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.UpdateStudentRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A student a teacher adds waits for the academic office: no login until approved. */
class PendingStudentApprovalTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final EducationUnitRepository schools = mock(EducationUnitRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final StudentAccountProvisioner accounts = mock(StudentAccountProvisioner.class);
    private final LmsOperationalCommandService service = new LmsOperationalCommandService(
            mock(ClassroomRepository.class), students, mock(StudentEnrollmentRepository.class), schools,
            mock(UserActivityRepository.class), users, accounts,
            mock(com.erg.ergspringboot.lms.LmsReadCacheInvalidator.class), null);
    private final UserAccessContext access =
            new UserAccessContext("actor-1", "tenant-1", List.of("school-1"), List.of("*"), null, null);
    private final User login = new User();

    @BeforeEach
    void setUp() {
        EducationUnit school = new EducationUnit();
        school.setId("school-1");
        school.setTenantId("tenant-1");
        when(schools.findByIdAndTenantId("school-1", "tenant-1")).thenReturn(Optional.of(school));
        when(students.saveAndFlush(any(Student.class))).thenAnswer(call -> call.getArgument(0));
        when(students.save(any(Student.class))).thenAnswer(call -> call.getArgument(0));
        login.setId("usr-1");
        login.setStatus("ACTIVE");
        when(users.findById("usr-1")).thenReturn(Optional.of(login));
        when(accounts.provision(any(), any(), any(), any(), any(), any(), any())).thenReturn("usr-1");
    }

    @Test
    void aTeacherAddedStudentWaitsForApprovalAndCannotLogIn() {
        var created = service.createStudent("school-1", request(), access, true);

        assertThat(created.status()).isEqualTo(LmsOperationalCommandService.PENDING_APPROVAL);
        assertThat(login.getStatus()).isEqualTo("INACTIVE");
    }

    @Test
    void anOfficeAddedStudentIsActiveAtOnce() {
        var created = service.createStudent("school-1", request(), access, false);

        assertThat(created.status()).isEqualTo("ACTIVE");
        assertThat(login.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void approvingActivatesTheStudentAndEnablesTheLogin() {
        Student pending = pendingStudent();

        var approved = service.decidePendingStudent("school-1", "student-1", true, access);

        assertThat(approved.status()).isEqualTo("ACTIVE");
        assertThat(login.getStatus()).isEqualTo("ACTIVE");
        assertThat(pending.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void rejectingArchivesTheStudentAndKeepsTheLoginOff() {
        pendingStudent();

        var rejected = service.decidePendingStudent("school-1", "student-1", false, access);

        assertThat(rejected.status()).isEqualTo("ARCHIVED");
        assertThat(login.getStatus()).isEqualTo("INACTIVE");
    }

    @Test
    void onlyAPendingStudentCanBeDecided() {
        pendingStudent().setStatus("ACTIVE");

        assertThatThrownBy(() -> service.decidePendingStudent("school-1", "student-1", true, access))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void anEditCannotSkipTheApproval() {
        pendingStudent();
        var activate = new UpdateStudentRequest(0L, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, "ACTIVE");

        assertThatThrownBy(() -> service.updateStudent("school-1", "student-1", activate, access))
                .isInstanceOf(ConflictException.class);
        assertThat(login.getStatus()).isEqualTo("INACTIVE");
    }

    private Student pendingStudent() {
        login.setStatus("INACTIVE");
        Student student = new Student();
        student.setId("student-1");
        student.setTenantId("tenant-1");
        student.setSchoolId("school-1");
        student.setStudentCode("HS-AAAAAA");
        student.setFullName("Nguyễn Văn A");
        student.setAuthUserId("usr-1");
        student.setStatus(LmsOperationalCommandService.PENDING_APPROVAL);
        when(students.findByTenantIdAndId("tenant-1", "student-1")).thenReturn(Optional.of(student));
        return student;
    }

    private static CreateStudentRequest request() {
        return new CreateStudentRequest(null, "Nguyễn Văn A", null, null, "a.nguyen", null, null, null, null,
                null, null, null, null, null, null, "ACTIVE", null, "123456");
    }
}
