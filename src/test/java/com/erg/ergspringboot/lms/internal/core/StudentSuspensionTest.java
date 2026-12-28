package com.erg.ergspringboot.lms.internal.core;

import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.UpdateStudentRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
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
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.authorization.Permission;
import com.erg.ergspringboot.users.persistence.authorization.Role;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignment;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** "Tạm ngưng": the admin suspends a student, which closes the login; putting them back opens it again. */
class StudentSuspensionTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final ClassroomRepository classrooms = mock(ClassroomRepository.class);
    private final StudentEnrollmentRepository enrollments = mock(StudentEnrollmentRepository.class);
    private final EducationUnitRepository schools = mock(EducationUnitRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final ClassAssignmentBackfill backfill = mock(ClassAssignmentBackfill.class);
    private final LmsReadCacheInvalidator caches = mock(LmsReadCacheInvalidator.class);
    private final LmsOperationalCommandService service = new LmsOperationalCommandService(classrooms, students, enrollments,
            schools, mock(UserActivityRepository.class), users, null, caches, backfill);
    private final UserAccessContext access =
            new UserAccessContext("actor-1", "tenant-1", List.of("school-1"), List.of("*"), null, null);
    private final User login = new User();
    private final Student student = new Student();
    private final AuthSession session = new AuthSession();

    @BeforeEach
    void setUp() {
        Role role = new Role();
        role.setName("student");
        Permission permission = new Permission();
        permission.setName("student.workspace.access");
        role.getPermissions().add(permission);
        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setRole(role);
        UserRoleAssignmentRepository assignments = mock(UserRoleAssignmentRepository.class);
        when(assignments.findActiveForUser(eq("usr-1"), eq("tenant-1"), any())).thenReturn(List.of(assignment));
        service.setStudentLoginSuspension(new StudentLoginSuspension(students, users, assignments, sessions, backfill, caches));
        EducationUnit school = new EducationUnit();
        school.setId("school-1");
        school.setTenantId("tenant-1");
        when(schools.findByIdAndTenantId("school-1", "tenant-1")).thenReturn(Optional.of(school));
        login.setId("usr-1");
        login.setTenantId("tenant-1");
        login.setStatus("ACTIVE");
        when(users.findByIdAndTenantId("usr-1", "tenant-1")).thenReturn(Optional.of(login));
        student.setId("student-1");
        student.setTenantId("tenant-1");
        student.setSchoolId("school-1");
        student.setAcademicClassId("class-1");
        student.setAuthUserId("usr-1");
        student.setStudentCode("HS1");
        student.setFullName("An");
        student.setStatus("ACTIVE");
        when(students.findByTenantIdAndId("tenant-1", "student-1")).thenReturn(Optional.of(student));
        when(students.findByTenantIdAndAuthUserId("tenant-1", "usr-1")).thenReturn(List.of(student));
        when(students.save(any(Student.class))).thenAnswer(call -> call.getArgument(0));
        when(sessions.findByUserIdAndTenantIdAndRevokedAtIsNull("usr-1", "tenant-1")).thenReturn(List.of(session));
    }

    @Test
    void suspendingClosesTheLoginAndItsSessionsAndComingBackOpensIt() {
        assertThat(update(null, "INACTIVE").status()).isEqualTo("INACTIVE");
        assertThat(login.getStatus()).isEqualTo("INACTIVE");
        assertThat(session.getRevokedAt()).isNotNull();
        verify(backfill, never()).grantOpenClassAssignments(any());

        assertThat(update(null, "ACTIVE").status()).isEqualTo("ACTIVE");
        assertThat(login.getStatus()).isEqualTo("ACTIVE");
        verify(backfill).grantOpenClassAssignments(student); // work given while away
    }

    @Test
    void anEditWithoutAStatusLeavesTheLoginAlone() {
        login.setStatus("INACTIVE"); // locked by the teacher
        update(null, null);
        assertThat(login.getStatus()).isEqualTo("INACTIVE");
    }

    @Test
    void aBlockedLoginStaysBlockedThroughASuspension() {
        login.setStatus("BLOCKED");
        update(null, "INACTIVE");
        update(null, "ACTIVE");
        assertThat(login.getStatus()).isEqualTo("BLOCKED");
    }

    @Test
    void aLoginStillUsedAtAnotherSchoolStaysOpen() {
        Student elsewhere = new Student();
        elsewhere.setId("student-2");
        elsewhere.setStatus("ENROLLED");
        when(students.findByTenantIdAndAuthUserId("tenant-1", "usr-1")).thenReturn(List.of(student, elsewhere));
        update(null, "INACTIVE");
        assertThat(login.getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void movingClassKeepsTheStatusAndLeavesTheOldClass() {
        Classroom target = new Classroom();
        target.setId("class-2");
        target.setTenantId("tenant-1");
        target.setSchoolId("school-1");
        when(classrooms.findByTenantIdAndId("tenant-1", "class-2")).thenReturn(Optional.of(target));
        when(enrollments.save(any(StudentEnrollment.class))).thenAnswer(call -> call.getArgument(0));

        var moved = update("class-2", null);

        assertThat(moved.academicClassId()).isEqualTo("class-2");
        assertThat(moved.status()).isEqualTo("ACTIVE"); // the teacher roster lists "active"
        verify(enrollments).leaveOtherClasses(eq("tenant-1"), eq("student-1"), eq("class-2"));
    }

    private com.erg.ergspringboot.common.response.lms.LmsOperationalResponses.StudentResponse update(String classId, String status) {
        return service.updateStudent("school-1", "student-1", new UpdateStudentRequest(0L, null, null, classId, null, null, null,
                null, null, null, null, null, null, null, null, null, status), access);
    }
}
