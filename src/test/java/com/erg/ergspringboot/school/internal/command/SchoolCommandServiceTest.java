package com.erg.ergspringboot.school.internal.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.request.school.SchoolRequests.CreateSchoolRequest;
import com.erg.ergspringboot.common.request.school.SchoolRequests.UpdateAcademicYearRequest;
import com.erg.ergspringboot.common.response.school.SchoolResponses.SchoolResponse;
import com.erg.ergspringboot.school.persistence.SchoolAcademicYear;
import com.erg.ergspringboot.school.persistence.SchoolGrade;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.school.persistence.SchoolAcademicYearRepository;
import com.erg.ergspringboot.school.persistence.SchoolGradeRepository;
import com.erg.ergspringboot.school.persistence.SchoolOperationalProfileRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SchoolCommandServiceTest {
    @Mock EducationUnitRepository unitRepository;
    @Mock SchoolOperationalProfileRepository profileRepository;
    @Mock SchoolAcademicYearRepository yearRepository;
    @Mock SchoolGradeRepository gradeRepository;
    @Mock ClassroomRepository classroomRepository;
    @Mock SchoolArchiveHolds archiveHolds;

    private SchoolCommandService service;
    private final UserAccessContext access = new UserAccessContext("user-1", "tenant-1", List.of("*"), List.of("*"), null, null);

    @BeforeEach
    void setUp() {
        service = new SchoolCommandService(unitRepository, profileRepository, yearRepository, gradeRepository, classroomRepository, archiveHolds,
                org.mockito.Mockito.mock(com.erg.ergspringboot.school.SchoolLocationStore.class));
        org.mockito.Mockito.lenient().when(gradeRepository.findByTenantIdAndSchoolIdAndAcademicYearIdOrderBySortOrderAsc(any(), any(), any()))
                .thenReturn(List.of());
    }

    @Test
    void createsPrimarySchoolWithComputedEndYearAndFiveDefaultGrades() {
        when(gradeRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SchoolResponse response = service.create(request("PRIMARY", 2025), access);

        ArgumentCaptor<SchoolAcademicYear> yearCaptor = ArgumentCaptor.forClass(SchoolAcademicYear.class);
        verify(yearRepository).save(yearCaptor.capture());
        assertThat(yearCaptor.getValue().getStartYear()).isEqualTo(2025);
        assertThat(yearCaptor.getValue().getEndYear()).isEqualTo(2026);
        assertThat(yearCaptor.getValue().getStatus()).isEqualTo("CURRENT");

        ArgumentCaptor<SchoolGrade> gradeCaptor = ArgumentCaptor.forClass(SchoolGrade.class);
        verify(gradeRepository, org.mockito.Mockito.times(5)).save(gradeCaptor.capture());
        assertThat(gradeCaptor.getAllValues()).extracting(SchoolGrade::getGradeCode)
                .containsExactly("1", "2", "3", "4", "5");
        assertThat(response.currentAcademicYear().displayName()).isEqualTo("2025–2026");
        assertThat(response.id()).isNotBlank();
    }

    @Test
    void doesNotCreateGradesForUniversity() {
        SchoolResponse response = service.create(request("UNIVERSITY", 2026), access);

        verify(gradeRepository, never()).save(any());
        assertThat(response.grades()).isEmpty();
        assertThat(response.currentAcademicYear().endYear()).isEqualTo(2027);
    }

    @Test
    void rejectsSameNameIgnoringCaseAndSurroundingSpaces() {
        com.erg.ergspringboot.users.persistence.organization.EducationUnit existing =
                new com.erg.ergspringboot.users.persistence.organization.EducationUnit();
        existing.setId("sch-1");
        existing.setName("TRƯỜNG KIỂM THỬ");
        existing.setStatus("ACTIVE");
        when(unitRepository.findByTenantIdOrderByNameAsc("tenant-1")).thenReturn(List.of(existing));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(request("PRIMARY", 2025), access))
                .isInstanceOf(com.erg.ergspringboot.exception.ConflictException.class)
                .hasMessage("Tên trường đã tồn tại");
        verify(unitRepository, never()).save(any());
    }

    @Test
    void everyAcademicYearAndGradeWriteEvictsTheSchoolDirectoryAndOperationsCaches() {
        for (String name : List.of("createAcademicYear", "updateAcademicYear", "activateAcademicYear", "closeAcademicYear", "syncDefaultGrades",
                "createGrade", "updateGrade")) {
            var method = java.util.Arrays.stream(SchoolCommandService.class.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(name)).findFirst().orElseThrow();
            var evict = method.getAnnotation(org.springframework.cache.annotation.CacheEvict.class);
            assertThat(evict).as(name).isNotNull();
            assertThat(evict.cacheNames()).containsExactlyInAnyOrder("lcmsSchoolDirectoryV2", "lcmsSchoolOperationsV2");
            assertThat(evict.allEntries()).isTrue();
        }
    }

    @Test
    void archiveLocksTheSchoolsClassesAndStudentsInsteadOfRefusingWhileClassesAreOpen() {
        stubSchool("ACTIVE");
        org.mockito.Mockito.lenient().when(classroomRepository.countByTenantIdAndSchoolIdAndStatusIgnoreCase(any(), any(), any())).thenReturn(3L);

        assertThat(service.archive("sch-1", access).status()).isEqualTo("ARCHIVED");
        verify(archiveHolds).archive("tenant-1", "sch-1", "user-1");
    }

    @Test
    void archivingAnArchivedSchoolAgainLocksNothingMore() {
        stubSchool("ARCHIVED");
        service.archive("sch-1", access);
        verify(archiveHolds, never()).archive(any(), any(), any());
    }

    @Test
    void restoreReopensWhatTheArchiveLockedAndPausesTheSchool() {
        stubSchool("ARCHIVED");
        assertThat(service.restore("sch-1", access).status()).isEqualTo("PAUSED");
        verify(archiveHolds).restore("tenant-1", "sch-1", "user-1");
    }

    @Test
    void setsTheDatesOfAnExistingYearAndRefusesAnEndBeforeTheStart() {
        SchoolAcademicYear year = new SchoolAcademicYear();
        year.setId("year-1"); year.setStartYear(2026); year.setEndYear(2027); year.setStatus("CURRENT");
        when(yearRepository.findByIdAndTenantIdAndSchoolId("year-1", "tenant-1", "sch-1")).thenReturn(java.util.Optional.of(year));
        org.mockito.Mockito.lenient().when(yearRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        java.time.LocalDate start = java.time.LocalDate.of(2026, 9, 5);

        var saved = service.updateAcademicYear("sch-1", "year-1", new UpdateAcademicYearRequest(0L, start, null), access);

        assertThat(saved.startsOn()).isEqualTo(start);
        assertThat(saved.endsOn()).isNull();
        org.junit.jupiter.api.Assertions.assertThrows(com.erg.ergspringboot.exception.BadRequestException.class,
                () -> service.updateAcademicYear("sch-1", "year-1", new UpdateAcademicYearRequest(0L, start, start.minusDays(1)), access));
        org.junit.jupiter.api.Assertions.assertThrows(com.erg.ergspringboot.exception.ConflictException.class,
                () -> service.updateAcademicYear("sch-1", "year-1", new UpdateAcademicYearRequest(7L, start, null), access));
    }

    private void stubSchool(String status) {
        com.erg.ergspringboot.users.persistence.organization.EducationUnit unit =
                new com.erg.ergspringboot.users.persistence.organization.EducationUnit();
        unit.setId("sch-1");
        unit.setStatus(status);
        when(unitRepository.findByIdAndTenantId("sch-1", "tenant-1")).thenReturn(java.util.Optional.of(unit));
        when(profileRepository.findBySchoolIdAndTenantId("sch-1", "tenant-1"))
                .thenReturn(java.util.Optional.of(new com.erg.ergspringboot.school.persistence.SchoolOperationalProfile()));
    }

    private CreateSchoolRequest request(String type, int startYear) {
        return new CreateSchoolRequest("Trường kiểm thử", type, startYear, "1 Đường A", "Quận 1",
                "Hiệu trưởng", "0900000000", "school@example.com", "ONBOARDING", null);
    }
}
