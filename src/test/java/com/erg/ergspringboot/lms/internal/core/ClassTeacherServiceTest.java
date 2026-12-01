package com.erg.ergspringboot.lms.internal.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lms.persistence.ClassTeacher;
import com.erg.ergspringboot.lms.persistence.ClassTeacherRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.PrincipalCache;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ClassTeacherServiceTest {

    private final ClassroomRepository classrooms = mock(ClassroomRepository.class);
    private final ClassTeacherRepository links = mock(ClassTeacherRepository.class);
    private final EducationUnitRepository schools = mock(EducationUnitRepository.class);
    private final UserDirectoryPort users = mock(UserDirectoryPort.class);
    private final PrincipalCache principals = mock(PrincipalCache.class);
    private final ClassTeacherService service = new ClassTeacherService(classrooms, links, mock(StudentRepository.class),
            schools, users, mock(UserActivityRepository.class), principals);
    private final UserAccessContext manager = new UserAccessContext("manager", "t1", List.of("school-a"), List.of(), null, null);

    @BeforeEach
    void seed() {
        when(schools.findByIdAndTenantId("school-a", "t1")).thenReturn(Optional.of(new EducationUnit()));
        when(classrooms.findByTenantIdAndSchoolIdOrderByNameAsc("t1", "school-a"))
                .thenReturn(List.of(classroom("6a"), classroom("6b"), classroom("7a")));
        // the teacher directory only lists active accounts holding a teacher role in this tenant
        when(users.findCalendarTeachersByTenant("t1"))
                .thenReturn(List.of(new UserAccountProjection("teacher", "t1", "Cô Lan", "lan@erg.test", "ACTIVE")));
    }

    @Test
    void replacesOnlyTheDifferenceAndDropsTheCachedScopeOfTheTeacher() {
        ClassTeacher kept = new ClassTeacher("t1", "6a", "teacher");
        ClassTeacher removed = new ClassTeacher("t1", "6b", "teacher");
        ClassTeacher colleague = new ClassTeacher("t1", "6b", "someone-else");
        when(links.findByTenantIdAndAcademicClassIdIn(any(), anyCollection())).thenReturn(List.of(kept, removed, colleague));

        assertThat(service.replace("school-a", "teacher", List.of("6a", "7a", "7a"), manager)).containsExactly("6a", "7a");

        verify(links).deleteAll(List.of(removed));
        @SuppressWarnings("unchecked") ArgumentCaptor<List<ClassTeacher>> saved = ArgumentCaptor.forClass(List.class);
        verify(links).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(ClassTeacher::getTenantId, ClassTeacher::getAcademicClassId,
                ClassTeacher::getTeacherUserId).containsExactly(org.assertj.core.groups.Tuple.tuple("t1", "7a", "teacher"));
        verify(principals).evictUser("teacher");
    }

    @Test
    void rejectsAClassOfAnotherSchoolOrTenant() {
        // "9z" is not among the classes this tenant has in school-a, whichever school or tenant owns it
        assertThatThrownBy(() -> service.replace("school-a", "teacher", List.of("6a", "9z"), manager))
                .isInstanceOf(BadRequestException.class);
        verify(links, never()).saveAll(any());
    }

    @Test
    void rejectsAStudentAccountAndATeacherOfAnotherTenant() {
        for (String notATeacherHere : List.of("student-login", "teacher-of-tenant-2")) {
            assertThatThrownBy(() -> service.replace("school-a", notATeacherHere, List.of("6a"), manager))
                    .isInstanceOf(BadRequestException.class);
        }
        verify(links, never()).saveAll(any());
    }

    @Test
    void aManagerOfAnotherSchoolOrTenantIsRefused() {
        assertThatThrownBy(() -> service.replace("school-b", "teacher", List.of(), manager))
                .isInstanceOf(ForbiddenException.class);
        UserAccessContext otherTenant = new UserAccessContext("m2", "t2", List.of("school-a"), List.of(), null, null);
        assertThatThrownBy(() -> service.read("school-a", otherTenant)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void readNamesAssignedTeachersAndListsCandidates() {
        when(links.findByTenantIdAndAcademicClassIdIn(any(), anyCollection()))
                .thenReturn(List.of(new ClassTeacher("t1", "6a", "teacher"), new ClassTeacher("t1", "6a", "former")));
        when(users.findByTenantIdAndIds(any(), anyCollection()))
                .thenReturn(List.of(new UserAccountProjection("former", "t1", "Thầy Minh", null, "ACTIVE")));

        var result = service.read("school-a", manager);

        assertThat(result.assignments()).extracting(a -> a.classId() + ":" + a.teacherName())
                .containsExactly("6a:Cô Lan", "6a:Thầy Minh");
        assertThat(result.candidates()).extracting(c -> c.id() + ":" + c.email()).containsExactly("teacher:lan@erg.test");
    }

    @Test
    void readListsEverySchoolATeacherIsInChargeOfButOnlySchoolsTheCallerMaySee() {
        Classroom elsewhere = classroom("9z");
        elsewhere.setSchoolId("school-b");
        Classroom sixA = classroom("6a");
        sixA.setName("6A");
        Classroom sevenA = classroom("7a");
        sevenA.setName("7A");
        when(links.findByTenantId("t1")).thenReturn(List.of(new ClassTeacher("t1", "7a", "teacher"),
                new ClassTeacher("t1", "6a", "teacher"), new ClassTeacher("t1", "9z", "teacher")));
        when(classrooms.findByTenantIdAndIdIn(any(), anyCollection())).thenReturn(List.of(sixA, sevenA, elsewhere));
        EducationUnit schoolA = new EducationUnit();
        schoolA.setId("school-a");
        schoolA.setTenantId("t1");
        schoolA.setName("THCS A");
        when(schools.findByIdInOrderByNameAsc(anyCollection())).thenReturn(List.of(schoolA));

        var result = service.read("school-a", manager).teacherSchools();

        // the manager only manages school-a, so the teacher's classes in school-b are left out
        assertThat(result).extracting(row -> row.teacherUserId() + "@" + row.schoolName() + row.classNames())
                .containsExactly("teacher@THCS A[6A, 7A]");
    }

    private static Classroom classroom(String id) {
        Classroom classroom = new Classroom();
        classroom.setId(id);
        classroom.setSchoolId("school-a");
        return classroom;
    }
}
