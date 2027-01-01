package com.erg.ergspringboot.lms.internal.core;

import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.CreateClassRequest;
import static com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.EnrollStudentRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolDirectoryWorkspace;
import com.erg.ergspringboot.common.response.school.SchoolOperationsResponses.SchoolOperationsWorkspace;
import com.erg.ergspringboot.config.LmsCacheDescriptorContributor;
import com.erg.ergspringboot.config.PlatformCacheDescriptorContributor;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.ClassroomRepository;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.cache.CacheDescriptor;
import com.erg.ergspringboot.platform.cache.CacheDescriptorRegistry;
import com.erg.ergspringboot.platform.cache.CacheFailurePolicy;
import com.erg.ergspringboot.platform.cache.CacheInvalidationService;
import com.erg.ergspringboot.platform.cache.CacheKeyFactory;
import com.erg.ergspringboot.platform.cache.CacheLoadCoordinator;
import com.erg.ergspringboot.platform.cache.ErgTieredCache;
import com.erg.ergspringboot.platform.cache.ErgTieredCacheManager;
import com.erg.ergspringboot.platform.cache.JacksonCacheValueCodec;
import com.erg.ergspringboot.platform.cache.LocalCacheGenerationService;
import com.erg.ergspringboot.platform.cache.NoOpRedisCacheStore;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.UserActivityRepository;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import tools.jackson.databind.json.JsonMapper;

/** PERF-05: a class/student write in one school must not empty the cached reads of the tenant's other schools. */
class LmsOperationalCacheScopeTest {
    private static final String TENANT = "tenant-1";
    private static final SchoolOperationsWorkspace OPERATIONS =
            new SchoolOperationsWorkspace(null, null, List.of(), List.of(), List.of(), List.of(), List.of(), null);

    private String currentTenant = TENANT;
    private final LocalCacheGenerationService generations = new LocalCacheGenerationService();
    private final ErgTieredCacheManager manager = manager();
    private final ClassroomRepository classrooms = mock(ClassroomRepository.class);
    private final StudentRepository students = mock(StudentRepository.class);
    private final StudentEnrollmentRepository enrollments = mock(StudentEnrollmentRepository.class);
    private final EducationUnitRepository schools = mock(EducationUnitRepository.class);
    private final LmsOperationalCommandService service = new LmsOperationalCommandService(
            classrooms, students, enrollments, schools,
            mock(UserActivityRepository.class), mock(UserRepository.class), null,
            new LmsReadCacheInvalidator(manager, new CacheInvalidationService(generations, message -> { })), null);
    private final UserAccessContext access =
            new UserAccessContext("actor-1", TENANT, List.of("*"), List.of("*"), null, null);

    @Test
    void creatingAClassDropsOnlyItsSchoolsCachesAndTheDirectory() {
        when(schools.findByIdAndTenantId("school-a", TENANT)).thenReturn(Optional.of(school("school-a")));
        when(classrooms.save(any(Classroom.class))).thenAnswer(call -> call.getArgument(0));
        currentTenant = "tenant-2";
        cache("lcmsSchoolOperations").put(operationsKey("school-a"), OPERATIONS);
        currentTenant = TENANT;
        fillBothSchools();

        service.createClass("school-a", new CreateClassRequest("10A", "10", "2026", null, "ACTIVE"), access);

        assertSchoolAGoneAndSchoolBKept();
        currentTenant = "tenant-2";
        assertThat(cache("lcmsSchoolOperations").get(operationsKey("school-a"))).as("another tenant's same school id").isNotNull();
    }

    @Test
    void enrollingDropsTheStudentsSchoolOnly() {
        Student student = new Student();
        student.setId("student-1");
        student.setTenantId(TENANT);
        student.setSchoolId("school-a");
        Classroom classroom = new Classroom();
        classroom.setId("class-1");
        classroom.setTenantId(TENANT);
        classroom.setSchoolId("school-a");
        when(students.findByTenantIdAndId(TENANT, "student-1")).thenReturn(Optional.of(student));
        when(classrooms.findByTenantIdAndId(TENANT, "class-1")).thenReturn(Optional.of(classroom));
        when(enrollments.save(any(StudentEnrollment.class))).thenAnswer(call -> call.getArgument(0));
        fillBothSchools();

        service.enroll(new EnrollStudentRequest("student-1", "class-1", "2026"), null, access);

        assertSchoolAGoneAndSchoolBKept();
    }

    /** A transferred student must not see the old class for up to 60 s: the write evicts that login's cached identity only. */
    @Test
    void enrollingEvictsTheStudentsCachedIdentityAndNoOtherLearners() {
        Student student = new Student();
        student.setId("student-1");
        student.setTenantId(TENANT);
        student.setSchoolId("school-a");
        student.setAuthUserId("usr-1");
        Classroom classroom = new Classroom();
        classroom.setId("class-2");
        classroom.setTenantId(TENANT);
        classroom.setSchoolId("school-a");
        when(students.findByTenantIdAndId(TENANT, "student-1")).thenReturn(Optional.of(student));
        when(classrooms.findByTenantIdAndId(TENANT, "class-2")).thenReturn(Optional.of(classroom));
        when(enrollments.save(any(StudentEnrollment.class))).thenAnswer(call -> call.getArgument(0));
        var oldClass = new com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity(
                "student-1", "usr-1", "class-1", "school-a", "An", "ENROLLED");
        var other = new com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity(
                "student-2", "usr-2", "class-1", "school-a", "Binh", "ENROLLED");
        cache("lmsStudentIdentity").put(List.of(TENANT, "usr-1"), oldClass);
        cache("lmsStudentIdentity").put(List.of(TENANT, "usr-2"), other);

        service.enroll(new EnrollStudentRequest("student-1", "class-2", "2026"), null, access);

        assertThat(cache("lmsStudentIdentity").get(List.of(TENANT, "usr-1"))).as("moved student re-reads the class").isNull();
        assertThat(cache("lmsStudentIdentity").get(List.of(TENANT, "usr-2")).get()).isEqualTo(other);
        assertThat(generations.current(TENANT, ErgTieredCache.scopeGenerationName("lmsStudentIdentity", "usr-1"))).isPositive();
        assertThat(generations.current(TENANT, "lmsStudentIdentity")).isZero();
    }

    /** A 3-student bulk enrolment bumps each scope generation once, not once per student. */
    @Test
    void bulkEnrollingEvictsEachScopeOnce() {
        Classroom classroom = new Classroom();
        classroom.setId("class-2");
        classroom.setTenantId(TENANT);
        classroom.setSchoolId("school-a");
        when(classrooms.findByTenantIdAndId(TENANT, "class-2")).thenReturn(Optional.of(classroom));
        when(enrollments.save(any(StudentEnrollment.class))).thenAnswer(call -> call.getArgument(0));
        var items = new ArrayList<com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.EnrollmentItem>();
        for (String id : List.of("student-1", "student-2", "student-3")) {
            Student student = new Student();
            student.setId(id);
            student.setTenantId(TENANT);
            student.setSchoolId("school-a");
            when(students.findByTenantIdAndId(TENANT, id)).thenReturn(Optional.of(student));
            items.add(new com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.EnrollmentItem(id, "class-2", "2026"));
        }

        service.bulkEnroll(new com.erg.ergspringboot.common.request.lms.LmsOperationalRequests.BulkEnrollRequest(items), null, access);

        assertThat(generations.current(TENANT, ErgTieredCache.scopeGenerationName("lmsClassesBySchool", "school-a"))).isBetween(1L, 2L);
    }

    @Test
    void aClassListRequestedWithoutSchoolIsKeyedByTheCallersCurrentSchool() throws Exception {
        String key = com.erg.ergspringboot.lms.internal.classroom.LmsClassroomQueryUseCase.class
                .getMethod("listClassesBySchool", String.class, UserAccessContext.class)
                .getAnnotation(org.springframework.cache.annotation.Cacheable.class).key();
        UserAccessContext caller = new UserAccessContext("actor-1", TENANT, List.of("school-a"), List.of(), "school-a", null);
        var context = new org.springframework.expression.spel.support.StandardEvaluationContext();
        context.setVariable("access", caller);
        var spel = new org.springframework.expression.spel.standard.SpelExpressionParser().parseExpression(key);

        for (String requested : java.util.Arrays.asList(null, " ", "school-a", " school-a ")) {
            context.setVariable("schoolId", requested);
            // Same scope as a write to school-a, so evictSchool reaches the entry (no stale class list).
            assertThat(((List<?>) spel.getValue(context)).get(1)).as("schoolId=%s", requested).isEqualTo("school-a");
        }
    }

    /** erg-system#697: the teacher reopens the timing dialog right after saving; the cached detail must be gone. */
    @Test
    void changingOnlyTheMinutesDropsTheTeachersCachedAssignmentDetail() {
        var assignments = mock(com.erg.ergspringboot.lms.persistence.AssignmentRepository.class);
        var assignment = new com.erg.ergspringboot.lms.persistence.Assignment();
        assignment.setId("as-1");
        assignment.setTenantId(TENANT);
        when(assignments.findById("as-1")).thenReturn(Optional.of(assignment));
        var commands = new LmsAssignmentCommandService(assignments,
                mock(com.erg.ergspringboot.lms.persistence.AssignmentResourceRepository.class),
                mock(com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository.class),
                mock(com.erg.ergspringboot.lms.persistence.StudentGroupMemberRepository.class), students,
                mock(com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository.class),
                new LmsReadCacheInvalidator(manager, new CacheInvalidationService(generations, message -> { })),
                mock(com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy.class),
                (com.erg.ergspringboot.platform.sync.LmsSyncOperationService) null, event -> { });
        List<Object> key = java.util.Arrays.asList(TENANT, "as-1", null, null, null);
        cache("lmsAssignmentProgress").put(key, new com.erg.ergspringboot.common.response.lms.LmsHomeworkWorkspaceResponses
                .AssignmentProgressWorkspaceResponse(TENANT, null, null, null));
        assertThat(cache("lmsAssignmentProgress").get(key)).as("cached before the save").isNotNull();

        commands.updateAssignment(access, "as-1",
                new com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest(
                        null, null, null, null, 60, null, null, null, null, null));

        assertThat(cache("lmsAssignmentProgress").get(key)).as("re-read after the save").isNull();
    }

    private void fillBothSchools() {
        for (String school : List.of("school-a", "school-b")) {
            cache("lcmsSchoolOperations").put(operationsKey(school), OPERATIONS);
            cache("lmsClassesBySchool").put(classesKey(school), "classes-" + school);
        }
        cache("lcmsSchoolDirectory").put(List.of(TENANT, "page-0"), new SchoolDirectoryWorkspace(List.of(), 0, 20, 0, 0, false, false));
    }

    private void assertSchoolAGoneAndSchoolBKept() {
        assertThat(cache("lcmsSchoolOperations").get(operationsKey("school-a"))).as("own school is not served stale").isNull();
        assertThat(cache("lmsClassesBySchool").get(classesKey("school-a"))).as("own school is not served stale").isNull();
        assertThat(cache("lcmsSchoolDirectory").get(List.of(TENANT, "page-0"))).as("directory spans schools").isNull();
        assertThat(cache("lcmsSchoolOperations").get(operationsKey("school-b")).get()).isEqualTo(OPERATIONS);
        assertThat(cache("lmsClassesBySchool").get(classesKey("school-b")).get()).isEqualTo("classes-school-b");
        // L2: only school-a's keys move to a new generation; the tenant-wide generation (all schools) stays put.
        assertThat(generations.current(TENANT, "lcmsSchoolOperations")).isZero();
        assertThat(generations.current(TENANT, ErgTieredCache.scopeGenerationName("lcmsSchoolOperations", "school-a"))).isPositive();
        assertThat(generations.current(TENANT, ErgTieredCache.scopeGenerationName("lcmsSchoolOperations", "school-b"))).isZero();
    }

    private static List<Object> operationsKey(String school) {
        return List.of(TENANT, school, true, true, true, true, Set.of("classes"));
    }

    private static List<Object> classesKey(String school) {
        return List.of(TENANT, school, "fingerprint");
    }

    private Cache cache(String name) {
        return manager.getCache(name);
    }

    private ErgTieredCacheManager manager() {
        JsonMapper mapper = JsonMapper.builder().build();
        List<CacheDescriptor<?>> descriptors = new ArrayList<>(new PlatformCacheDescriptorContributor().descriptors(mapper));
        descriptors.addAll(new LmsCacheDescriptorContributor().descriptors(mapper));
        return new ErgTieredCacheManager(new CacheDescriptorRegistry(descriptors), new CacheKeyFactory(mapper),
                new JacksonCacheValueCodec(mapper), NoOpRedisCacheStore.INSTANCE, () -> currentTenant, generations,
                new CacheFailurePolicy(3, Duration.ofSeconds(1)), new CacheLoadCoordinator(), Set.of(),
                new CacheInvalidationService(generations, message -> { }));
    }

    private static EducationUnit school(String id) {
        EducationUnit school = new EducationUnit();
        school.setId(id);
        school.setTenantId(TENANT);
        return school;
    }
}
