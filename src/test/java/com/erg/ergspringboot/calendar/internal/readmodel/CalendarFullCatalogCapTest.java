package com.erg.ergspringboot.calendar.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.calendar.persistence.CalendarEventTeacherRepository;
import com.erg.ergspringboot.calendar.persistence.CalendarRoomRepository;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarCatalogResponse;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory;
import com.erg.ergspringboot.lms.LmsClassDirectory.ClassroomView;
import com.erg.ergspringboot.lms.LmsClassDirectory;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.users.EducationUnitDirectory;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

class CalendarFullCatalogCapTest {

    private final LmsClassDirectory classrooms = mock(LmsClassDirectory.class);
    private final CalendarFullCatalogQueryUseCase catalog = new CalendarFullCatalogQueryUseCase(
            mock(CalendarEventTeacherRepository.class), classrooms, mock(CurriculumCatalogDirectory.Subjects.class),
            mock(CurriculumCatalogDirectory.Levels.class), mock(EducationUnitDirectory.class), mock(CalendarRoomRepository.class),
            mock(UserDirectoryPort.class));

    private List<ClassroomView> classes(int count) {
        List<ClassroomView> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ClassroomView c = new ClassroomView("c" + i, null, null, "Class " + i, null, null, null, null);
            list.add(c);
        }
        return list;
    }

    private CalendarCatalogResponse load(int classCount) {
        when(classrooms.findByTenantIdAndSchoolIdInOrderByNameAsc(eq("t1"), anyList(), any(Pageable.class)))
                .thenReturn(classes(classCount));
        return catalog.catalog("t1", List.of("s1"), OffsetDateTime.now(), OffsetDateTime.now().plusDays(7));
    }

    @Test
    void overTheCapTheFirst500AreKeptAndTheFlagIsSet() {
        CalendarCatalogResponse response = load(501);

        assertThat(response.classes()).hasSize(500);
        assertThat(response.classes().getFirst().id()).isEqualTo("c0");
        assertThat(response.catalogTruncated()).isTrue();
    }

    @Test
    void atTheCapNothingIsCut() {
        CalendarCatalogResponse response = load(500);

        assertThat(response.classes()).hasSize(500);
        assertThat(response.catalogTruncated()).isFalse();
    }
}
