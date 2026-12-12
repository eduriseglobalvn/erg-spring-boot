package com.erg.ergspringboot.calendar.internal.bulk;

import com.erg.ergspringboot.common.request.calendar.CalendarRequests.CalendarBulkCreateRequest;
import com.erg.ergspringboot.common.request.calendar.CalendarRequests.CalendarBulkRowRequest;
import com.erg.ergspringboot.calendar.persistence.CalendarRoom;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.calendar.persistence.CalendarRoomRepository;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.lms.LmsClassDirectory.ClassroomView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.LevelView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.SubjectView;
import com.erg.ergspringboot.lms.LmsClassDirectory;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory;
import com.erg.ergspringboot.users.EducationUnitDirectory;
import com.erg.ergspringboot.calendar.internal.support.CalendarExpansionService.ReferenceData;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Loads and validates the reference snapshot shared by Calendar bulk commands. */
@Service
public class CalendarBulkReferenceDataUseCase {

    private static final String ACTIVE = "ACTIVE";

    private final ObjectProvider<LmsClassDirectory> classrooms;
    private final ObjectProvider<CurriculumCatalogDirectory.Subjects> subjects;
    private final ObjectProvider<CurriculumCatalogDirectory.Levels> levels;
    private final ObjectProvider<UserDirectoryPort> users;
    private final ObjectProvider<CalendarRoomRepository> rooms;
    private final ObjectProvider<EducationUnitDirectory> schools;

    @Autowired
    public CalendarBulkReferenceDataUseCase(
            ObjectProvider<LmsClassDirectory> classrooms,
            ObjectProvider<CurriculumCatalogDirectory.Subjects> subjects,
            ObjectProvider<CurriculumCatalogDirectory.Levels> levels,
            ObjectProvider<UserDirectoryPort> users,
            ObjectProvider<CalendarRoomRepository> rooms,
            ObjectProvider<EducationUnitDirectory> schools) {
        this.classrooms = classrooms;
        this.subjects = subjects;
        this.levels = levels;
        this.users = users;
        this.rooms = rooms;
        this.schools = schools;
    }

    /** Compatibility constructor for direct unit tests and legacy callers. */
    public CalendarBulkReferenceDataUseCase(
            LmsClassDirectory classrooms,
            CurriculumCatalogDirectory.Subjects subjects,
            CurriculumCatalogDirectory.Levels levels,
            UserDirectoryPort users,
            CalendarRoomRepository rooms,
            EducationUnitDirectory schools) {
        this.classrooms = provider(classrooms);
        this.subjects = provider(subjects);
        this.levels = provider(levels);
        this.users = provider(users);
        this.rooms = provider(rooms);
        this.schools = provider(schools);
    }

    public ReferenceData load(String tenantId, String schoolId, CalendarBulkCreateRequest input) {
        LmsClassDirectory classroomRepository = require(classrooms, "classroom repository");
        CurriculumCatalogDirectory.Subjects subjectRepository = require(subjects, "subject repository");
        CurriculumCatalogDirectory.Levels levelRepository = require(levels, "level repository");
        UserDirectoryPort userRepository = require(users, "user repository");
        CalendarRoomRepository roomRepository = require(rooms, "room repository");
        EducationUnitDirectory schoolRepository = require(schools, "education-unit repository");

        Map<String, ClassroomView> classMap = classroomRepository
                .findByTenantIdAndSchoolIdOrderByNameAsc(tenantId, schoolId).stream()
                .collect(Collectors.toMap(ClassroomView::id, Function.identity()));
        Map<String, SubjectView> subjectMap = subjectRepository
                .findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(tenantId, ACTIVE, org.springframework.data.domain.PageRequest.of(0, 500)).stream()
                .collect(Collectors.toMap(SubjectView::id, Function.identity()));

        Set<String> subjectIds = input.rows().stream()
                .map(CalendarBulkRowRequest::subjectId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());
        Map<String, LevelView> levelMap = new HashMap<>();
        if (!subjectIds.isEmpty()) {
            levelMap = levelRepository
                    .findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                            tenantId, subjectIds, ACTIVE)
                    .stream().collect(Collectors.toMap(LevelView::id, Function.identity()));
        }

        Set<String> userIds = new HashSet<>();
        for (CalendarBulkRowRequest row : input.rows()) {
            if (row.mainTeacherIds() != null) userIds.addAll(row.mainTeacherIds());
            if (row.assistantTeacherIds() != null) userIds.addAll(row.assistantTeacherIds());
        }
        Map<String, UserAccountProjection> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            userMap = userRepository.findActiveByTenantIdAndIds(tenantId, userIds).stream()
                    .collect(Collectors.toMap(UserAccountProjection::id, Function.identity()));
        }

        Set<String> requestedRoomIds = input.rows().stream()
                .map(CalendarBulkRowRequest::roomId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());
        if (!requestedRoomIds.isEmpty()) {
            Set<String> availableRoomIds = roomRepository
                    .findByTenantIdAndSchoolIdAndStatus(tenantId, schoolId, ACTIVE).stream()
                    .map(CalendarRoom::getId).collect(Collectors.toSet());
            Set<String> unavailableRoomIds = new LinkedHashSet<>(requestedRoomIds);
            unavailableRoomIds.removeAll(availableRoomIds);
            if (!unavailableRoomIds.isEmpty()) {
                throw new IllegalArgumentException(
                        "Room is not active in the selected tenant/school: " + unavailableRoomIds);
            }
        }

        Map<String, EducationUnitView> schoolMap = new HashMap<>();
        if (schoolId != null && !schoolId.isBlank()) {
            schoolMap = schoolRepository.findByIdInOrderByNameAsc(List.of(schoolId)).stream()
                    .collect(Collectors.toMap(EducationUnitView::id, Function.identity()));
        }
        return new ReferenceData(classMap, subjectMap, levelMap, userMap, schoolMap);
    }

    private static <T> ObjectProvider<T> provider(T value) {
        return new ObjectProvider<>() {
            @Override public T getObject(Object... args) { return value; }
            @Override public T getIfAvailable() { return value; }
            @Override public T getIfUnique() { return value; }
            @Override public T getObject() { return value; }
        };
    }

    private static <T> T require(ObjectProvider<T> provider, String label) {
        T value = provider == null ? null : provider.getIfAvailable();
        if (value == null) throw new IllegalStateException("Calendar " + label + " is not available");
        return value;
    }
}
