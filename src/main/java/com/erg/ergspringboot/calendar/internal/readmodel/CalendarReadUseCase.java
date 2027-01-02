package com.erg.ergspringboot.calendar.internal.readmodel;

import com.erg.ergspringboot.calendar.CalendarReadPort;
import com.erg.ergspringboot.common.response.calendar.CalendarResponses.*;
import com.erg.ergspringboot.calendar.CalendarBatchResponses.*;
import com.erg.ergspringboot.calendar.persistence.CalendarEvent;
import com.erg.ergspringboot.calendar.persistence.CalendarEventTeacher;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import com.erg.ergspringboot.calendar.persistence.CalendarBatchRepository;
import com.erg.ergspringboot.calendar.persistence.CalendarEventRepository;
import com.erg.ergspringboot.calendar.persistence.CalendarEventTeacherRepository;
import com.erg.ergspringboot.calendar.persistence.CalendarRoomRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumLevelRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubjectRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import com.erg.ergspringboot.users.UserDirectoryPort;
import com.erg.ergspringboot.calendar.TeacherPeriod;
import java.time.LocalDate;
import java.util.List;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Calendar read-model application service. It owns orchestration while the
 * public module facade remains technology independent.
 */
@Primary
@Service
@Transactional(value = "postgresTransactionManager", readOnly = true)
public class CalendarReadUseCase implements CalendarReadPort {

    private final CalendarCatalogQueryUseCase catalogQueries;
    private final CalendarScheduleBatchQueryUseCase scheduleBatchQueries;
    private final CalendarWorkspaceQueryUseCase workspaceQueries;
    private final CalendarReferenceMapsQueryUseCase referenceQueries;
    private final CalendarEventDetailQueryUseCase eventDetails;
    private final CalendarTeacherPeriodsQueryUseCase teacherPeriods;

    /** Own proxy, so the class-level cache applies; null in plain unit tests. */
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private CalendarReadUseCase self;

    /** Cache bean of the filter catalog; null in plain unit tests, which then read it directly. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CalendarCatalogCache catalogCache;

    /** Catalog search read; null in plain unit tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CalendarCatalogSearchUseCase catalogSearch;

    public CalendarReadUseCase(
            CalendarEventRepository eventRepository,
            CalendarEventTeacherRepository eventTeacherRepository,
            ClassroomRepository classroomRepository,
            CurriculumSubjectRepository subjectRepository,
            CurriculumLevelRepository levelRepository,
            EducationUnitRepository educationUnitRepository,
            CalendarRoomRepository roomRepository,
            UserDirectoryPort userDirectory,
            UserRepository legacyUserRepository,
            StudentRepository studentRepository,
            CalendarBatchRepository batchRepository,
            CalendarCatalogQueryUseCase catalogQueries,
            CalendarScheduleBatchQueryUseCase scheduleBatchQueries,
            CalendarPermissionsQueryUseCase permissionQueries,
            CalendarEventResponseAssembler eventResponses,
            CalendarWorkspaceAssembler workspaceAssembler) {
        this.catalogQueries = catalogQueries;
        this.scheduleBatchQueries = scheduleBatchQueries;
        this.referenceQueries = new CalendarReferenceMapsQueryUseCase(
                educationUnitRepository, classroomRepository, subjectRepository,
                levelRepository, legacyUserRepository);
        this.teacherPeriods = new CalendarTeacherPeriodsQueryUseCase(
                eventRepository, eventTeacherRepository, classroomRepository, subjectRepository, levelRepository);
        this.eventDetails = new CalendarEventDetailQueryUseCase(
                eventRepository, eventTeacherRepository, referenceQueries, eventResponses);
        CalendarFullCatalogQueryUseCase fullCatalogQueries = new CalendarFullCatalogQueryUseCase(
                eventTeacherRepository, classroomRepository, subjectRepository, levelRepository,
                educationUnitRepository, roomRepository, userDirectory);
        this.workspaceQueries = new CalendarWorkspaceQueryUseCase(
                eventRepository, eventTeacherRepository, studentRepository,
                this::buildReferenceMaps,
                (tenantId, schoolIds, from, to) -> catalogCache == null ? fullCatalogQueries.catalog(tenantId, schoolIds, from, to)
                        : catalogCache.catalog(tenantId, schoolIds, from, to, fullCatalogQueries::catalog),
                eventResponses::response,
                workspaceAssembler::filterOptions,
                workspaceAssembler::laneSummaries,
                permissionQueries::permissions);
    }

    @Override
    public CalendarEventResponse eventDetail(String tenantId, String eventId) {
        return eventDetails.detail(tenantId, eventId);
    }

    @Override
    public List<TeacherPeriod> teacherPeriods(String tenantId, String teacherUserId, LocalDate from, LocalDate to) {
        return teacherPeriods.teacherPeriods(tenantId, teacherUserId, from, to);
    }

    @Override
    public java.util.Set<String> teachersWithPeriodStarting(
            String tenantId, java.util.Collection<String> teacherUserIds, java.time.Instant from, java.time.Instant to) {
        return teacherPeriods.teachersStarting(tenantId, teacherUserIds, from, to);
    }

    @Override
    public List<CalendarRoomOptionResponse> activeRooms(String tenantId, String schoolId) {
        return catalogQueries.activeRooms(tenantId, schoolId);
    }

    @Override
    @Cacheable(cacheNames = "calendarWorkspace",
            key = "{#tenantId, #schoolIds, #from, #to, #viewMode, #teacherIds, #classIds, #subjectIds, #levelIds, #statuses, #principal.userId(), #principal.permissions(), #principal.deniedPermissions()}")
    public CalendarWorkspaceResponse lcmsTeachingCalendarWorkspace(
            String tenantId,
            List<String> schoolIds,
            String from,
            String to,
            String viewMode,
            List<String> teacherIds,
            List<String> classIds,
            List<String> subjectIds,
            List<String> levelIds,
            List<String> statuses,
            ErgPrincipal principal) {
        return workspaceQueries.lcms(
                tenantId, schoolIds, from, to, viewMode,
                teacherIds, classIds, subjectIds, levelIds, statuses, principal);
    }

    @Override
    @Cacheable(cacheNames = "calendarWorkspace",
            key = "{#tenantId, #teacherUserId, #from, #to, #viewMode, #schoolIds, #classIds, #subjectIds, #levelIds, #statuses, #principal.userId(), #principal.permissions(), #principal.deniedPermissions()}")
    public CalendarWorkspaceResponse teacherTeachingCalendarWorkspace(
            String tenantId,
            String teacherUserId,
            String from,
            String to,
            String viewMode,
            List<String> schoolIds,
            List<String> classIds,
            List<String> subjectIds,
            List<String> levelIds,
            List<String> statuses,
            ErgPrincipal principal) {
        return workspaceQueries.teacher(
                tenantId, teacherUserId, from, to, viewMode,
                schoolIds, classIds, subjectIds, levelIds, statuses, principal);
    }

    @Override
    public CalendarWorkspaceResponse studentTeachingCalendarWorkspace(
            String tenantId,
            String studentUserId,
            String from,
            String to,
            String viewMode,
            List<String> subjectIds,
            List<String> levelIds,
            List<String> statuses,
            ErgPrincipal principal) {
        String classId = workspaceQueries.studentClassId(tenantId, studentUserId, from, to, subjectIds, levelIds);
        CalendarReadUseCase cached = self == null ? this : self;
        return workspaceQueries.withPermissions(
                cached.studentClassWorkspace(tenantId, classId, from, to, viewMode, subjectIds, levelIds), principal);
    }

    /** One body per class, not per student: classmates share it; the permission block is added outside the cache. */
    @Cacheable(cacheNames = "calendarWorkspace", sync = true,
            key = "{'studentClass', #tenantId, #academicClassId, #from, #to, #viewMode, #subjectIds, #levelIds}")
    public CalendarWorkspaceResponse studentClassWorkspace(
            String tenantId, String academicClassId, String from, String to, String viewMode,
            List<String> subjectIds, List<String> levelIds) {
        return workspaceQueries.studentClassBody(tenantId, academicClassId, from, to, viewMode, subjectIds, levelIds);
    }

    @Override
    public CalendarBatchPageResponse teachingScheduleBatches(
            String tenantId, String schoolId, String status, Integer page, Integer size) {
        return scheduleBatchQueries.list(tenantId, schoolId, status, page, size);
    }

    @Override
    public CalendarBatchDetailResponse teachingScheduleBatch(String tenantId, String batchId) {
        return scheduleBatchQueries.detail(tenantId, batchId);
    }

    @Override
    public com.erg.ergspringboot.calendar.CalendarCatalogSearchResponse catalogSearch(
            String tenantId, String kind, List<String> schoolIds, String q, Integer page, Integer size) {
        if (catalogSearch == null) throw new IllegalStateException("Calendar catalog search is not available");
        return catalogSearch.search(tenantId, kind, schoolIds, q, page, size);
    }

    private CalendarReferenceMaps buildReferenceMaps(
            String tenantId,
            List<String> schoolIds,
            List<CalendarEvent> events,
            List<CalendarEventTeacher> teacherAssignments) {
        return referenceQueries.load(tenantId, schoolIds, events, teacherAssignments);
    }
}
