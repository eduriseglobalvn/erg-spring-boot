package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.ConflictException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * erg-system#586: a teacher reports that a student left, the academic office takes the student off the roll (login
 * off, nothing deleted) or puts them back; classes merge into one and the merged classes are archived, never deleted.
 */
class StudentWithdrawalAndClassMergeTest {

    private final ClassroomRepository classrooms = mock(ClassroomRepository.class);
    private final StudentRepository students = mock(StudentRepository.class);
    private final StudentEnrollmentRepository enrollments = mock(StudentEnrollmentRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ClassAssignmentBackfill backfill = mock(ClassAssignmentBackfill.class);
    private final StudentRollService service = new StudentRollService(
            classrooms, students, enrollments, mock(EducationUnitRepository.class),
            mock(UserActivityRepository.class), users,
            mock(com.erg.ergspringboot.lms.LmsReadCacheInvalidator.class), backfill);
    private final UserAccessContext access =
            new UserAccessContext("teacher-1", "tenant-1", List.of("school-1"), List.of("*"), null, null);
    private final User login = new User();
    private final Classroom classA = classroom("class-a");
    private final Classroom classB = classroom("class-b");

    @BeforeEach
    void setUp() {
        when(students.save(any(Student.class))).thenAnswer(call -> call.getArgument(0));
        when(classrooms.save(any(Classroom.class))).thenAnswer(call -> call.getArgument(0));
        when(enrollments.save(any(StudentEnrollment.class))).thenAnswer(call -> call.getArgument(0));
        when(enrollments.findByTenantIdAndStudentIdAndClassIdAndAcademicYear(any(), any(), any(), any())).thenReturn(Optional.empty());
        login.setId("usr-1");
        login.setStatus("ACTIVE");
        login.setAccountType("STUDENT");
        when(users.findById("usr-1")).thenReturn(Optional.of(login));
    }

    @Test
    void aReportedStudentStaysOnTheRollUntilTheOfficeDecides() {
        Student student = student("student-1", "class-a", "ACTIVE");

        var reported = service.requestWithdrawal(classA, "student-1", "  Chuyển trường  ", access);

        assertThat(reported.status()).isEqualTo("ACTIVE");
        assertThat(student.getWithdrawalRequestedAt()).isNotNull();
        assertThat(student.getWithdrawalRequestedBy()).isEqualTo("teacher-1");
        assertThat(student.getWithdrawalReason()).isEqualTo("Chuyển trường");
        assertThat(login.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void aTeacherCannotReportAStudentOfAnotherClassOrOneWhoAlreadyLeft() {
        student("student-1", "class-b", "ACTIVE");
        assertThatThrownBy(() -> service.requestWithdrawal(classA, "student-1", null, access))
                .isInstanceOf(ResourceNotFoundException.class);

        student("student-2", "class-a", "ARCHIVED");
        assertThatThrownBy(() -> service.requestWithdrawal(classA, "student-2", null, access))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void takingTheReportBackClearsIt() {
        Student student = student("student-1", "class-a", "ACTIVE");
        service.requestWithdrawal(classA, "student-1", "Nghỉ hẳn", access);

        service.cancelWithdrawal(classA, "student-1", access);

        assertThat(student.getWithdrawalRequestedAt()).isNull();
        assertThat(student.getWithdrawalReason()).isNull();
        assertThat(student.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void theOfficeTakesTheStudentOffTheRollAndTurnsTheLoginOffKeepingTheReason() {
        Student student = student("student-1", "class-a", "ENROLLED");
        service.requestWithdrawal(classA, "student-1", "Chuyển trường", access);

        var left = service.deactivate("school-1", "student-1", access);

        assertThat(left.status()).isEqualTo("ARCHIVED");
        assertThat(login.getStatus()).isEqualTo("INACTIVE");
        assertThat(student.getWithdrawalReason()).isEqualTo("Chuyển trường");
        verify(students, never()).delete(any());
        // repeating the command changes nothing
        assertThat(service.deactivate("school-1", "student-1", access).status()).isEqualTo("ARCHIVED");
    }

    @Test
    void aStaffLoginLinkedToAStudentRowIsNeverTurnedOff() {
        login.setAccountType("TEACHER");
        student("student-1", "class-a", "ACTIVE");

        service.deactivate("school-1", "student-1", access);

        assertThat(login.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void restoringPutsTheStudentBackOnTheRollWithTheLoginOn() {
        Student student = student("student-1", "class-a", "ACTIVE");
        service.requestWithdrawal(classA, "student-1", "Nghỉ hẳn", access);
        service.deactivate("school-1", "student-1", access);

        var back = service.restore("school-1", "student-1", access);

        assertThat(back.status()).isEqualTo("ACTIVE");
        assertThat(login.getStatus()).isEqualTo("ACTIVE");
        assertThat(student.getWithdrawalRequestedAt()).isNull();
        verify(backfill).grantOpenClassAssignments(student); // work given while they were away
    }

    @Test
    void aStudentWaitingForApprovalGoesThroughApprovalNotThroughDeactivation() {
        student("student-1", "class-a", LmsOperationalCommandService.PENDING_APPROVAL);

        assertThatThrownBy(() -> service.deactivate("school-1", "student-1", access)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.restore("school-1", "student-1", access)).isInstanceOf(ConflictException.class);
    }

    @Test
    void mergingMovesEveryStudentAndArchivesTheMergedClassWithoutDeletingIt() {
        Student onRoll = student("student-1", "class-a", "ACTIVE");
        Student left = student("student-2", "class-a", "ARCHIVED");
        when(students.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-1", "class-a")).thenReturn(List.of(onRoll, left));

        var target = service.mergeClasses("school-1", "class-b", List.of("class-a", "class-b", "class-a"), access);

        assertThat(target.id()).isEqualTo("class-b");
        assertThat(onRoll.getAcademicClassId()).isEqualTo("class-b");
        assertThat(onRoll.getStatus()).isEqualTo("ACTIVE");
        // a student who had left moves with the class but stays off the roll
        assertThat(left.getAcademicClassId()).isEqualTo("class-b");
        assertThat(left.getStatus()).isEqualTo("ARCHIVED");
        assertThat(classA.getStatus()).isEqualTo("ARCHIVED");
        assertThat(classB.getStatus()).isEqualTo("ACTIVE");
        verify(classrooms, never()).delete(any());
        verify(enrollments).save(any(StudentEnrollment.class)); // one row: only the student on the roll
    }

    @Test
    void mergingNeedsAnotherClassAndALiveTarget() {
        assertThatThrownBy(() -> service.mergeClasses("school-1", "class-b", List.of("class-b"), access))
                .isInstanceOf(com.erg.ergspringboot.exception.BadRequestException.class);

        classB.setStatus("ARCHIVED");
        assertThatThrownBy(() -> service.mergeClasses("school-1", "class-b", List.of("class-a"), access))
                .isInstanceOf(ConflictException.class);
    }

    private Classroom classroom(String id) {
        Classroom classroom = new Classroom();
        classroom.setId(id);
        classroom.setTenantId("tenant-1");
        classroom.setSchoolId("school-1");
        classroom.setName(id);
        classroom.setAcademicYear("2026-2027");
        classroom.setStatus("ACTIVE");
        when(classrooms.findByTenantIdAndId("tenant-1", id)).thenReturn(Optional.of(classroom));
        return classroom;
    }

    private Student student(String id, String classId, String status) {
        Student student = new Student();
        student.setId(id);
        student.setTenantId("tenant-1");
        student.setSchoolId("school-1");
        student.setAcademicClassId(classId);
        student.setStudentCode(id);
        student.setFullName("Học sinh " + id);
        student.setAuthUserId("usr-1");
        student.setStatus(status);
        when(students.findByTenantIdAndId("tenant-1", id)).thenReturn(Optional.of(student));
        return student;
    }
}
