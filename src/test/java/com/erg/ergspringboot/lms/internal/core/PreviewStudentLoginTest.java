package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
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

/** "Xem như học sinh": one hidden test student per class, reused until the teacher starts over. */
class PreviewStudentLoginTest {

    private final StudentRepository students = mock(StudentRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final StudentAccountProvisioner accounts = mock(StudentAccountProvisioner.class);
    private final LmsOperationalCommandService service = new LmsOperationalCommandService(
            mock(ClassroomRepository.class), students, mock(StudentEnrollmentRepository.class), mock(EducationUnitRepository.class),
            mock(UserActivityRepository.class), users, accounts,
            mock(com.erg.ergspringboot.lms.LmsReadCacheInvalidator.class), null);
    private final UserAccessContext access =
            new UserAccessContext("teacher-1", "tenant-1", List.of("school-1"), List.of("*"), null, null);
    private final Classroom classroom = new Classroom();

    @BeforeEach
    void setUp() {
        classroom.setId("class-1");
        classroom.setSchoolId("school-1");
        classroom.setTenantId("tenant-1");
        when(students.saveAndFlush(any(Student.class))).thenAnswer(call -> call.getArgument(0));
        when(students.save(any(Student.class))).thenAnswer(call -> call.getArgument(0));
        when(accounts.provision(any(), any(), any(), any(), any(), any(), any())).thenReturn("usr-new");
        User oldLogin = new User();
        oldLogin.setId("usr-old");
        oldLogin.setStatus("ACTIVE");
        when(users.findById("usr-old")).thenReturn(Optional.of(oldLogin));
    }

    @Test
    void theFirstPreviewCreatesAHiddenTestStudent() {
        when(students.findFirstByTenantIdAndAcademicClassIdAndPreviewTrueAndStatus("tenant-1", "class-1", "ENROLLED"))
                .thenReturn(Optional.empty());

        assertThat(service.previewStudentLogin(access, classroom, false)).isEqualTo("usr-new");
        verify(accounts).provision(eq(access), eq("school-1"), anyString(), any(),
                eq(LmsOperationalCommandService.PREVIEW_STUDENT_NAME), any(), anyString());
    }

    @Test
    void laterPreviewsReuseTheSameTestStudent() {
        when(students.findFirstByTenantIdAndAcademicClassIdAndPreviewTrueAndStatus("tenant-1", "class-1", "ENROLLED"))
                .thenReturn(Optional.of(existing()));

        assertThat(service.previewStudentLogin(access, classroom, false)).isEqualTo("usr-old");
        verify(accounts, never()).provision(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void startingOverArchivesTheOldOneAndMakesAFreshOne() {
        Student old = existing();
        when(students.findFirstByTenantIdAndAcademicClassIdAndPreviewTrueAndStatus("tenant-1", "class-1", "ENROLLED"))
                .thenReturn(Optional.of(old));

        assertThat(service.previewStudentLogin(access, classroom, true)).isEqualTo("usr-new");
        assertThat(old.getStatus()).isEqualTo("ARCHIVED");
        assertThat(users.findById("usr-old").orElseThrow().getStatus()).isEqualTo("INACTIVE");
    }

    private Student existing() {
        Student student = new Student();
        student.setId("student-old");
        student.setTenantId("tenant-1");
        student.setSchoolId("school-1");
        student.setAcademicClassId("class-1");
        student.setPreview(true);
        student.setAuthUserId("usr-old");
        student.setStatus("ENROLLED");
        return student;
    }
}
