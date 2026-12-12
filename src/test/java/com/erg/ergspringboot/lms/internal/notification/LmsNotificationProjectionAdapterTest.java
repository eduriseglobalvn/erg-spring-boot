package com.erg.ergspringboot.lms.internal.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.lms.LmsNotificationProjection.HandIn;
import com.erg.ergspringboot.lms.LmsNotificationProjection.Submitter;
import com.erg.ergspringboot.lms.persistence.ClassTeacher;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.lms.persistence.AssignmentProgressCountRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRepository;
import com.erg.ergspringboot.lms.persistence.ClassTeacherRepository;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.lms.persistence.projection.AssignmentCountProjection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LmsNotificationProjectionAdapterTest {

    private final AssignmentProgressCountRepository counts = mock(AssignmentProgressCountRepository.class);
    private final StudentRepository students = mock(StudentRepository.class);
    private final ClassroomRepository classrooms = mock(ClassroomRepository.class);
    private final ClassTeacherRepository classTeachers = mock(ClassTeacherRepository.class);
    private final EducationUnitRepository schools = mock(EducationUnitRepository.class);
    private final LmsNotificationProjectionAdapter adapter = new LmsNotificationProjectionAdapter(
            mock(AssignmentRepository.class), mock(AssignmentRecipientRepository.class), students, counts,
            classrooms, classTeachers, schools);

    @Test
    void submitterCarriesTheClassAndSchoolFallingBackToTheStudentsOwnClass() {
        Student student = new Student();
        student.setFullName("An");
        student.setAuthUserId("user-9");
        student.setAcademicClassId("own-class");
        when(students.findByTenantIdAndId("erg", "stu-1")).thenReturn(Optional.of(student));
        when(classrooms.findByTenantIdAndId("erg", "own-class")).thenReturn(Optional.of(classroom("own-class", "3/1", null)));
        EducationUnit school = new EducationUnit();
        school.setName("TH X");
        when(schools.findByIdAndTenantId("school-1", "erg")).thenReturn(Optional.of(school));

        assertThat(adapter.submitter("erg", "stu-1", null))
                .contains(new Submitter("An", "user-9", "own-class", "3/1", "TH X"));
    }

    @Test
    void classManagersAreTheHomeroomTeacherAndTheAssignedTeachersOnce() {
        when(classrooms.findByTenantIdAndId("erg", "class-1")).thenReturn(Optional.of(classroom("class-1", "3/1", "homeroom")));
        when(classTeachers.findByTenantIdAndAcademicClassIdIn("erg", List.of("class-1"))).thenReturn(List.of(
                new ClassTeacher("erg", "class-1", "subject"), new ClassTeacher("erg", "class-1", "homeroom")));

        assertThat(adapter.classManagers("erg", "class-1")).containsExactly("homeroom", "subject");
        assertThat(adapter.classManagers("erg", null)).isEmpty();
    }

    private static Classroom classroom(String id, String name, String homeroomTeacherId) {
        Classroom classroom = new Classroom();
        classroom.setId(id);
        classroom.setName(name);
        classroom.setSchoolId("school-1");
        classroom.setHomeroomTeacherId(homeroomTeacherId);
        return classroom;
    }

    @Test
    void savedRecipientsWinOverTheClassRosterAndEmptyAssignmentsAreLeftOut() {
        List<String> ids = List.of("picked", "whole-class", "nobody");
        // "picked" has saved recipient rows (3 of a 40-student class); "whole-class" has none so the roster counts.
        when(counts.countClassRosterRecipients(eq("erg"), any())).thenReturn(List.of(
                new AssignmentCountProjection("whole-class", 40L)));
        when(counts.countSavedRecipients(eq("erg"), any())).thenReturn(List.of(
                new AssignmentCountProjection("picked", 3L), new AssignmentCountProjection("nobody", 0L)));
        when(counts.countSubmittedRecipients("erg", ids)).thenReturn(List.of(
                new AssignmentCountProjection("picked", 1L), new AssignmentCountProjection("whole-class", 38L)));

        var handIns = adapter.handIns("erg", ids);

        assertThat(handIns).containsOnlyKeys("picked", "whole-class");
        assertThat(handIns.get("picked")).isEqualTo(new HandIn(3, 1));
        assertThat(handIns.get("picked").missing()).isEqualTo(2);
        assertThat(handIns.get("whole-class").missing()).isEqualTo(2);
    }
}
