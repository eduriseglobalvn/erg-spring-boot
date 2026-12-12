package com.erg.ergspringboot.calendar.internal.readmodel;

import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarCatalogResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarClassOptionResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarFilterOptionResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarLevelOptionResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarRoomOptionResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarSubjectOptionResponse;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.CalendarTeacherOptionResponse;
import com.erg.ergspringboot.lms.LmsClassDirectory.ClassroomView;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory.SubjectView;
import com.erg.ergspringboot.users.EducationUnitView;
import com.erg.ergspringboot.calendar.persistence.CalendarEventTeacherRepository;
import com.erg.ergspringboot.calendar.persistence.CalendarRoomRepository;
import com.erg.ergspringboot.calendar.persistence.projection.CalendarTeacherColorProjection;
import com.erg.ergspringboot.lms.LmsClassDirectory;
import com.erg.ergspringboot.curriculum.CurriculumCatalogDirectory;
import com.erg.ergspringboot.users.EducationUnitDirectory;
import com.erg.ergspringboot.users.UserAccountProjection;
import com.erg.ergspringboot.users.UserDirectoryPort;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;

/** Owns full catalog composition while the compatibility facade keeps caching and transactions. */
public final class CalendarFullCatalogQueryUseCase {

    private static final List<String> DEFAULT_STATUSES = List.of("DRAFT", "PUBLISHED");
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final int MAX_CATALOG_OPTIONS = 500;

    private final CalendarEventTeacherRepository eventTeacherRepository;
    private final LmsClassDirectory classroomRepository;
    private final CurriculumCatalogDirectory.Subjects subjectRepository;
    private final CurriculumCatalogDirectory.Levels levelRepository;
    private final EducationUnitDirectory educationUnitRepository;
    private final CalendarRoomRepository roomRepository;
    private final UserDirectoryPort userDirectory;

    public CalendarFullCatalogQueryUseCase(
            CalendarEventTeacherRepository eventTeacherRepository,
            LmsClassDirectory classroomRepository,
            CurriculumCatalogDirectory.Subjects subjectRepository,
            CurriculumCatalogDirectory.Levels levelRepository,
            EducationUnitDirectory educationUnitRepository,
            CalendarRoomRepository roomRepository,
            UserDirectoryPort userDirectory) {
        this.eventTeacherRepository = eventTeacherRepository;
        this.classroomRepository = classroomRepository;
        this.subjectRepository = subjectRepository;
        this.levelRepository = levelRepository;
        this.educationUnitRepository = educationUnitRepository;
        this.roomRepository = roomRepository;
        this.userDirectory = userDirectory;
    }

    public CalendarCatalogResponse catalog(
            String tenantId,
            List<String> schoolIds,
            OffsetDateTime from,
            OffsetDateTime to) {
        // Keep repository access on the transaction-bound request thread. The facade owns
        // the read-only transaction and invokes this object synchronously.
        List<EducationUnitView> schools = schoolIds != null && !schoolIds.isEmpty()
                ? educationUnitRepository.findByTenantIdAndIdInOrderByNameAsc(
                        tenantId, schoolIds, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1))
                : List.of();
        List<ClassroomView> classes = schoolIds != null && !schoolIds.isEmpty()
                ? nonNull(classroomRepository.findByTenantIdAndSchoolIdInOrderByNameAsc(
                        tenantId, schoolIds, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                        () -> classroomRepository.findByTenantIdAndSchoolIdInOrderByNameAsc(tenantId, schoolIds))
                : List.of();
        List<SubjectView> subjects = nonNull(subjectRepository.findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                        tenantId, STATUS_ACTIVE, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                () -> subjectRepository.findByTenantIdAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(tenantId, STATUS_ACTIVE));
        Map<String, String> teacherColorKeys = findTeacherColorKeys(tenantId, schoolIds, from, to);
        List<UserAccountProjection> scopedTeachers = findTeachers(tenantId, schoolIds);
        List<CalendarRoomOptionResponse> roomOptions = schoolIds == null || schoolIds.isEmpty() ? List.of()
                : nonNull(roomRepository.findByTenantIdAndSchoolIdInAndStatus(
                        tenantId, schoolIds, STATUS_ACTIVE, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                        () -> roomRepository.findByTenantIdAndSchoolIdInAndStatus(
                                tenantId, schoolIds, STATUS_ACTIVE)).stream()
                        .map(room -> new CalendarRoomOptionResponse(
                                room.getId(), room.getName(), room.getSchoolId()))
                        .toList();
        // Over the cap the first MAX_CATALOG_OPTIONS (stable order) are kept and the flag tells the client to use catalog search.
        boolean[] cut = {false};
        schools = cap(schools, cut);
        classes = cap(classes, cut);
        subjects = cap(subjects, cut);
        scopedTeachers = cap(scopedTeachers, cut);
        roomOptions = cap(roomOptions, cut);

        Map<String, EducationUnitView> schoolMap = schools.stream()
                .collect(Collectors.toMap(EducationUnitView::id, Function.identity()));

        List<CalendarFilterOptionResponse> schoolOptions = schools.stream()
                .map(school -> new CalendarFilterOptionResponse(
                        school.id(), school.name(), 0, null))
                .toList();
        List<CalendarClassOptionResponse> classOptions = classes.stream()
                .map(classroom -> new CalendarClassOptionResponse(
                        classroom.id(), classroom.schoolId(), classroom.name(),
                        classroom.grade(), classroom.academicYear()))
                .toList();
        List<CalendarSubjectOptionResponse> subjectOptions = subjects.stream()
                .map(subject -> new CalendarSubjectOptionResponse(subject.id(), subject.name()))
                .toList();

        Set<String> subjectIds = subjects.stream().map(SubjectView::id).collect(Collectors.toSet());
        List<CalendarLevelOptionResponse> levelOptions = subjectIds.isEmpty() ? List.of()
                : nonNull(levelRepository.findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                        tenantId, subjectIds, STATUS_ACTIVE, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                        () -> levelRepository.findByTenantIdAndSubjectIdInAndStatusIgnoreCaseOrderBySortOrderAscNameAsc(
                                tenantId, subjectIds, STATUS_ACTIVE)).stream()
                        .map(level -> new CalendarLevelOptionResponse(
                                level.id(), level.subjectId(), level.name(), level.sortOrder()))
                        .toList();
        levelOptions = cap(levelOptions, cut);

        Set<String> scopedTeacherIds = scopedTeachers.stream()
                .map(UserAccountProjection::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> referencedTeacherIds = new LinkedHashSet<>();
        referencedTeacherIds.addAll(findHomeroomTeacherIds(tenantId, schoolIds));
        referencedTeacherIds.addAll(teacherColorKeys.keySet());
        List<String> assignmentOnlyTeacherIds = cap(referencedTeacherIds.stream()
                .filter(id -> !scopedTeacherIds.contains(id))
                .toList(), cut);
        List<UserAccountProjection> assignmentOnlyTeachers = assignmentOnlyTeacherIds.isEmpty() ? List.of()
                // A deactivated or locked account is never offered for scheduling, even when it still has periods.
                : userDirectory.findByTenantIdAndIds(tenantId, assignmentOnlyTeacherIds).stream()
                        .filter(teacher -> teacher.status() == null || "ACTIVE".equalsIgnoreCase(teacher.status()))
                        .toList();
        List<UserAccountProjection> teachers = new ArrayList<>(scopedTeachers);
        teachers.addAll(assignmentOnlyTeachers);
        teachers = cap(teachers, cut);

        List<CalendarTeacherOptionResponse> teacherOptions = teachers.stream()
                .map(teacher -> new CalendarTeacherOptionResponse(
                    teacher.id(), teacher.displayName(), teacherColorKeys.get(teacher.id())))
                .toList();
        return new CalendarCatalogResponse(
                schoolOptions, classOptions, teacherOptions, teacherOptions,
                subjectOptions, levelOptions, roomOptions, cut[0]);
    }

    private List<UserAccountProjection> findTeachers(String tenantId, List<String> schoolIds) {
        if (schoolIds == null || schoolIds.isEmpty()) {
            return sortUsers(nonNull(userDirectory.findCalendarTeachersByTenant(
                    tenantId, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                    () -> userDirectory.findCalendarTeachersByTenant(tenantId)));
        }
        return sortUsers(nonNull(userDirectory.findCalendarTeachersByTenantAndSchoolIds(
                tenantId, schoolIds, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                () -> userDirectory.findCalendarTeachersByTenantAndSchoolIds(tenantId, schoolIds)));
    }

    private List<String> findHomeroomTeacherIds(String tenantId, List<String> schoolIds) {
        if (schoolIds == null || schoolIds.isEmpty()) {
            return nonNull(classroomRepository.findHomeroomTeacherIdsByTenant(
                    tenantId, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                    () -> classroomRepository.findHomeroomTeacherIdsByTenant(tenantId));
        }
        return nonNull(classroomRepository.findHomeroomTeacherIdsByTenantAndSchoolIds(
                tenantId, schoolIds, PageRequest.of(0, MAX_CATALOG_OPTIONS + 1)),
                () -> classroomRepository.findHomeroomTeacherIdsByTenantAndSchoolIds(tenantId, schoolIds));
    }

    private Map<String, String> findTeacherColorKeys(
            String tenantId,
            List<String> schoolIds,
            OffsetDateTime from,
            OffsetDateTime to) {
        if (schoolIds == null || schoolIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> teacherColorKeys = new LinkedHashMap<>();
        for (CalendarTeacherColorProjection assignment : eventTeacherRepository.findTeacherColorKeysInRange(
                tenantId, schoolIds, from, to, DEFAULT_STATUSES)) {
            if (assignment.teacherUserId() != null) {
                teacherColorKeys.putIfAbsent(assignment.teacherUserId(), assignment.colorKey());
            }
        }
        return teacherColorKeys;
    }

    private List<UserAccountProjection> sortUsers(List<UserAccountProjection> users) {
        if (users == null || users.isEmpty()) {
            return List.of();
        }
        return users.stream()
                .filter(user -> user != null && user.id() != null)
                .sorted(Comparator.comparing(UserAccountProjection::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private <T> List<T> cap(List<T> options, boolean[] cut) {
        if (options == null || options.size() <= MAX_CATALOG_OPTIONS) return options;
        cut[0] = true;
        return List.copyOf(options.subList(0, MAX_CATALOG_OPTIONS));
    }

    private <T> List<T> nonNull(List<T> primary, Supplier<List<T>> fallback) {
        return primary == null ? fallback.get() : primary;
    }
}
