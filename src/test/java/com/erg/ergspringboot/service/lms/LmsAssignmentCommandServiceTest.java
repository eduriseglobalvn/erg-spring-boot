package com.erg.ergspringboot.service.lms;

import com.erg.ergspringboot.lms.internal.core.LmsAssignmentCommandService;
import com.erg.ergspringboot.lms.internal.core.LmsAssignmentService;
import com.erg.ergspringboot.lms.internal.core.LmsClassroomService;
import com.erg.ergspringboot.lms.internal.core.LmsStudentService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.request.quiz.AssignmentRequests.CreateAssignmentRequest;
import com.erg.ergspringboot.common.response.quiz.AssignmentResponses.CreateAssignmentResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipient;
import com.erg.ergspringboot.lms.persistence.AssignmentResource;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentGroupMember;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import com.erg.ergspringboot.lms.persistence.AssignmentRecipientRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentRepository;
import com.erg.ergspringboot.lms.persistence.AssignmentResourceRepository;
import com.erg.ergspringboot.lms.persistence.StudentGroupMemberRepository;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LmsAssignmentCommandServiceTest {

    @Mock private AssignmentRepository assignmentRepository;
    @Mock private AssignmentResourceRepository resourceRepository;
    @Mock private AssignmentRecipientRepository recipientRepository;
    @Mock private StudentGroupMemberRepository studentGroupMemberRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private QuizVersionRepository quizVersionRepository;
    @Mock private CacheManager cacheManager;
    @Mock private Cache lmsHomeworkWorkspaceCache;
    @Mock private Cache lmsClassWorkspaceCache;
    @Mock private Cache lmsAssignmentProgressCache;
    @Mock private Cache lmsStudentAssignmentsCache;
    @Mock private Cache studentDashboardCache;
    @Mock private Cache quizAssignmentReportCache;
    @Mock private Cache quizQuestionAnalyticsCache;

    @Mock private LmsClassroomService classrooms;
    @Mock private LmsAssignmentService assignmentService;
    private com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy policy;
    private LmsAssignmentCommandService service;
    private final com.erg.ergspringboot.platform.security.UserAccessContext admin =
            new com.erg.ergspringboot.platform.security.UserAccessContext("teacher-1", "tenant-a", List.of("*"), List.of("*"), null, null);

    @BeforeEach
    void setUp() {
        policy = new com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy(assignmentService,
                classrooms, org.mockito.Mockito.mock(LmsStudentService.class), recipientRepository, resourceRepository,
                org.mockito.Mockito.mock(com.erg.ergspringboot.lms.LmsCallerPermissions.class));
        service = new LmsAssignmentCommandService(
                assignmentRepository, resourceRepository, recipientRepository,
                studentGroupMemberRepository, studentRepository, quizVersionRepository,
                new com.erg.ergspringboot.lms.LmsReadCacheInvalidator(cacheManager, (com.erg.ergspringboot.platform.cache.CacheInvalidationService) null),
                policy, (com.erg.ergspringboot.platform.sync.LmsSyncOperationService) null, event -> { });
        when(classrooms.findByTenantIdAndId(eq("tenant-a"), anyString())).thenAnswer(invocation -> {
            com.erg.ergspringboot.lms.persistence.Classroom classroom = new com.erg.ergspringboot.lms.persistence.Classroom();
            classroom.setId(invocation.getArgument(1));
            classroom.setSchoolId("school-1");
            return Optional.of(classroom);
        });
        when(cacheManager.getCache("lmsHomeworkWorkspace")).thenReturn(lmsHomeworkWorkspaceCache);
        when(cacheManager.getCache("lmsClassWorkspace")).thenReturn(lmsClassWorkspaceCache);
        when(cacheManager.getCache("lmsAssignmentProgress")).thenReturn(lmsAssignmentProgressCache);
        when(cacheManager.getCache("lmsStudentAssignments")).thenReturn(lmsStudentAssignmentsCache);
        when(cacheManager.getCache("studentDashboard")).thenReturn(studentDashboardCache);
        when(cacheManager.getCache("quizAssignmentReport")).thenReturn(quizAssignmentReportCache);
        when(cacheManager.getCache("quizQuestionAnalytics")).thenReturn(quizQuestionAnalyticsCache);
        when(assignmentRepository.save(any(Assignment.class))).thenAnswer(invocation -> {
            Assignment a = invocation.getArgument(0);
            if (a.getId() == null) {
                a.setId("assignment-1");
            }
            return a;
        });
        when(resourceRepository.save(any(AssignmentResource.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(recipientRepository.save(any(AssignmentRecipient.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(resourceRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(recipientRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        org.springframework.transaction.support.TransactionSynchronizationManager.clear();
    }

    private Student student(String id, String classId) {
        Student s = new Student();
        s.setId(id);
        s.setTenantId("tenant-a");
        s.setAcademicClassId(classId);
        s.setAuthUserId("user-" + id);
        return s;
    }

    private QuizVersion activeVersion(String quizId) {
        QuizVersion v = new QuizVersion();
        v.setId("ver-" + quizId);
        v.setQuizId(quizId);
        v.setTenantId("tenant-a");
        v.setVersionLabel("v1");
        v.setVersionNumber(1);
        v.setIsActive(true);
        return v;
    }

    @Test
    void createClassModePinsActiveVersionAndFlattensRecipients() {
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-1"))
                .thenReturn(List.of(student("s1", "class-1"), student("s2", "class-1")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(eq(List.of("quiz-1")), eq("tenant-a")))
                .thenReturn(List.of(activeVersion("quiz-1")));
        when(quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue("quiz-1", "tenant-a"))
                .thenReturn(Optional.of(activeVersion("quiz-1")));

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework 1", List.of("quiz-1"), "class", "class-1", null, null, null, null, null, null, null);

        CreateAssignmentResponse response = service.create(admin, "idem-1", request);

        assertThat(response.recipientCount()).isEqualTo(2);
        assertThat(response.resources()).singleElement()
                .satisfies(resource -> {
                    assertThat(resource.quizId()).isEqualTo("quiz-1");
                    assertThat(resource.quizVersionId()).isEqualTo("ver-quiz-1");
                });
        // One flattened recipient row per resolved student (spec §1.8).
        verify(recipientRepository).saveAll(anyList());

        ArgumentCaptor<Assignment> captor = ArgumentCaptor.forClass(Assignment.class);
        verify(assignmentRepository).save(captor.capture());
        Assignment saved = captor.getValue();
        // Legacy columns are still filled so old read projections keep working during transition.
        assertThat(saved.getAcademicClassId()).isEqualTo("class-1");
        assertThat(saved.getQuizId()).isEqualTo("quiz-1");
        assertThat(saved.getRecipientMode()).isEqualTo("class");
        assertThat(saved.getIdempotencyKey()).isEqualTo("idem-1");
        verify(lmsHomeworkWorkspaceCache).clear();
        verify(lmsClassWorkspaceCache).clear();
        verify(lmsAssignmentProgressCache).clear();
        verify(lmsStudentAssignmentsCache).clear();
        verify(studentDashboardCache).clear();
        verify(quizAssignmentReportCache).clear();
        verify(quizQuestionAnalyticsCache).clear();
    }

    @Test
    void createGivesEveryTickedPackageItsOwnAssignment() {
        // BUG-059: two ticked packages used to become one assignment of the first quiz only.
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-1"))
                .thenReturn(List.of(student("s1", "class-1")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(anyList(), eq("tenant-a")))
                .thenAnswer(invocation -> invocation.<List<String>>getArgument(0).stream().map(this::activeVersion).toList());
        java.util.concurrent.atomic.AtomicInteger ids = new java.util.concurrent.atomic.AtomicInteger();
        when(assignmentRepository.save(any(Assignment.class))).thenAnswer(invocation -> {
            Assignment a = invocation.getArgument(0);
            if (a.getId() == null) a.setId("assignment-" + ids.incrementAndGet());
            return a;
        });

        CreateAssignmentResponse response = service.create(admin, "idem-2", new CreateAssignmentRequest(
                null, List.of("quiz-1", "quiz-2"), "class", "class-1", null, null, null, null, null, null, null));

        ArgumentCaptor<Assignment> captor = ArgumentCaptor.forClass(Assignment.class);
        verify(assignmentRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(Assignment::getQuizId).containsExactly("quiz-1", "quiz-2");
        assertThat(captor.getAllValues()).extracting(Assignment::getIdempotencyKey).containsExactly("idem-2", "idem-2#2");
        assertThat(response.assignmentId()).isEqualTo("assignment-1");
        assertThat(response.resources()).singleElement().satisfies(r -> assertThat(r.quizId()).isEqualTo("quiz-1"));
    }

    @Test
    void createNudgesEachRecipientsOpenTabs() {
        com.erg.ergspringboot.platform.realtime.RealtimeHub hub = org.mockito.Mockito.mock(com.erg.ergspringboot.platform.realtime.RealtimeHub.class);
        service.setRealtime(hub);
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-1"))
                .thenReturn(List.of(student("s1", "class-1"), student("s2", "class-1")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(eq(List.of("quiz-1")), eq("tenant-a")))
                .thenReturn(List.of(activeVersion("quiz-1")));
        when(quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue("quiz-1", "tenant-a"))
                .thenReturn(Optional.of(activeVersion("quiz-1")));

        service.create(admin, "idem-push", new CreateAssignmentRequest(
                "Homework 1", List.of("quiz-1"), "class", "class-1", null, null, null, null, null, null, null));

        verify(hub).publishAfterCommit("student:user-s1", "assignments", java.util.Map.of());
        verify(hub).publishAfterCommit("student:user-s2", "assignments", java.util.Map.of());
    }

    @Test
    void createPersistsExplicitOfflineOptIn() {
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-1"))
                .thenReturn(List.of(student("s1", "class-1")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(eq(List.of("quiz-1")), eq("tenant-a")))
                .thenReturn(List.of(activeVersion("quiz-1")));
        when(quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue("quiz-1", "tenant-a"))
                .thenReturn(Optional.of(activeVersion("quiz-1")));

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Offline homework", List.of("quiz-1"), "class", "class-1", null, null,
                null, null, null, null, null, true);

        service.create(admin, "idem-offline", request);

        ArgumentCaptor<Assignment> captor = ArgumentCaptor.forClass(Assignment.class);
        verify(assignmentRepository).save(captor.capture());
        assertThat(captor.getValue().isOfflineAllowed()).isTrue();
    }

    @Test
    void createIsIdempotentOnKey() {
        Assignment existing = new Assignment();
        existing.setId("assignment-existing");
        existing.setRecipientCount(3);
        when(assignmentRepository.findByTenantIdAndIdempotencyKey("tenant-a", "idem-dup"))
                .thenReturn(Optional.of(existing));
        when(resourceRepository.findByAssignmentIdOrderByOrderIndexAsc("assignment-existing"))
                .thenReturn(List.of());

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework", List.of("quiz-1"), "class", "class-1", null, null, null, null, null, null, null);

        CreateAssignmentResponse response = service.create(admin, "idem-dup", request);

        assertThat(response.assignmentId()).isEqualTo("assignment-existing");
        assertThat(response.recipientCount()).isEqualTo(3);
        // Replay returns the existing assignment without creating a new one.
        verify(assignmentRepository, never()).save(any(Assignment.class));
        verify(lmsHomeworkWorkspaceCache, never()).clear();
        verify(lmsClassWorkspaceCache, never()).clear();
        verify(lmsAssignmentProgressCache, never()).clear();
        verify(lmsStudentAssignmentsCache, never()).clear();
        verify(studentDashboardCache, never()).clear();
        verify(quizAssignmentReportCache, never()).clear();
        verify(quizQuestionAnalyticsCache, never()).clear();
    }

    @Test
    void createRejectsAQuizAnotherTeacherBuilt() {
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-1"))
                .thenReturn(List.of(student("s1", "class-1")));
        when(quizVersionRepository.countTeacherQuizzesNotOwnedBy("tenant-a", List.of("quiz-theirs"), admin.userId()))
                .thenReturn(1L);

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework", List.of("quiz-theirs"), "class", "class-1", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(admin, null, request))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
    }

    @Test
    void createRejectsQuizWithNoPublishedVersion() {
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-1"))
                .thenReturn(List.of(student("s1", "class-1")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(eq(List.of("quiz-unpub")), eq("tenant-a")))
                .thenReturn(List.of());
        when(quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue("quiz-unpub", "tenant-a"))
                .thenReturn(Optional.empty());

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework", List.of("quiz-unpub"), "class", "class-1", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(admin, null, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("no published version");
    }

    @Test
    void createGroupModeResolvesMembership() {
        StudentGroupMember m1 = new StudentGroupMember();
        m1.setGroupId("group-1");
        m1.setStudentId("s1");
        m1.setTenantId("tenant-a");
        when(studentGroupMemberRepository.findByGroupIdAndTenantId("group-1", "tenant-a"))
                .thenReturn(List.of(m1));
        when(studentRepository.findByTenantIdAndIdIn(eq("tenant-a"), any())).thenReturn(List.of(student("s1", "class-9")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(eq(List.of("quiz-1")), eq("tenant-a")))
                .thenReturn(List.of(activeVersion("quiz-1")));
        when(quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue("quiz-1", "tenant-a"))
                .thenReturn(Optional.of(activeVersion("quiz-1")));

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Group HW", List.of("quiz-1"), "group", null, "group-1", null, null, null, null, null, null);

        CreateAssignmentResponse response = service.create(admin, null, request);

        assertThat(response.recipientCount()).isEqualTo(1);
        verify(recipientRepository).saveAll(anyList());
    }

    @Test
    void createRejectsZeroRecipients() {
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "empty-class"))
                .thenReturn(List.of());

        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework", List.of("quiz-1"), "class", "empty-class", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(admin, null, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("zero recipients");
    }

    @Test
    void createRejectsMissingQuizIds() {
        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework", List.of(), "class", "class-1", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(admin, null, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("quizId");
        verify(assignmentRepository, never()).save(any(Assignment.class));
    }

    @Test
    void teacherOutsideTheAssignmentClassCannotUpdateOrDeleteIt() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-9");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-9a2");
        when(assignmentRepository.findById("assignment-9")).thenReturn(Optional.of(assignment));
        var otherTeacher = new com.erg.ergspringboot.platform.security.UserAccessContext(
                "teacher-6a1", "tenant-a", List.of("school-1"), List.of("class-6a1"), null, null);

        assertThatThrownBy(() -> service.delete(otherTeacher, "assignment-9"))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
        assertThatThrownBy(() -> service.updateAssignment(otherTeacher, "assignment-9",
                new com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest(
                        null, null, null, null, null, null, "archived", null)))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
        verify(assignmentRepository, never()).delete(any(Assignment.class));
    }

    @Test
    void deleteAnswers409WhenStudentsAlreadyStartedTheAssignment() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-9");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-1");
        when(assignmentRepository.findById("assignment-9")).thenReturn(Optional.of(assignment));
        var attempts = org.mockito.Mockito.mock(com.erg.ergspringboot.lms.persistence.AttemptRepository.class);
        when(attempts.existsByTenantIdAndAssignmentId("tenant-a", "assignment-9")).thenReturn(true);
        service.setAttemptRepository(attempts);

        assertThatThrownBy(() -> service.delete(admin, "assignment-9"))
                .isInstanceOf(com.erg.ergspringboot.lms.internal.core.AssignmentHasAttemptsException.class)
                .hasFieldOrPropertyWithValue("code", "ASSIGNMENT_HAS_ATTEMPTS");
        verify(recipientRepository, never()).deleteByAssignmentId(anyString());
        verify(assignmentRepository, never()).delete(any(Assignment.class));
    }

    private final com.erg.ergspringboot.platform.security.UserAccessContext teacherOfA =
            new com.erg.ergspringboot.platform.security.UserAccessContext(
                    "teacher-a", "tenant-a", List.of("school-1"), List.of("class-A"), null, null);
    private final com.erg.ergspringboot.platform.security.UserAccessContext teacherOfB =
            new com.erg.ergspringboot.platform.security.UserAccessContext(
                    "teacher-b", "tenant-a", List.of("school-1"), List.of("class-B"), null, null);

    /** A group "group-ab" holding s-a (class A) and s-b (class B), owned by the given user and tied to the given class. */
    private void groupSpanningAAndB(String ownerUserId, String groupClassId) {
        var groups = org.mockito.Mockito.mock(com.erg.ergspringboot.lms.persistence.StudentGroupRepository.class);
        var group = new com.erg.ergspringboot.lms.persistence.StudentGroup();
        group.setTenantId("tenant-a");
        group.setOwnerUserId(ownerUserId);
        group.setClassId(groupClassId);
        when(groups.findByIdAndTenantId("group-ab", "tenant-a")).thenReturn(Optional.of(group));
        service.setStudentGroupRepository(groups);
        StudentGroupMember a = new StudentGroupMember();
        a.setGroupId("group-ab");
        a.setStudentId("s-a");
        StudentGroupMember b = new StudentGroupMember();
        b.setGroupId("group-ab");
        b.setStudentId("s-b");
        when(studentGroupMemberRepository.findByGroupIdAndTenantId("group-ab", "tenant-a")).thenReturn(List.of(a, b));
        when(studentRepository.findByTenantIdAndIdIn(eq("tenant-a"), any()))
                .thenReturn(List.of(student("s-a", "class-A"), student("s-b", "class-B")));
        when(quizVersionRepository.findByQuizIdInAndTenantIdAndIsActiveTrue(eq(List.of("quiz-1")), eq("tenant-a")))
                .thenReturn(List.of(activeVersion("quiz-1")));
        when(quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue("quiz-1", "tenant-a"))
                .thenReturn(Optional.of(activeVersion("quiz-1")));
    }

    private CreateAssignmentRequest groupRequest() {
        return new CreateAssignmentRequest("Group HW", List.of("quiz-1"), "group", null, "group-ab",
                null, null, null, null, null, null);
    }

    @Test
    void aClassATeacherAssignsThroughTheirOwnGroupEvenWhenItHoldsAClassBStudent() {
        groupSpanningAAndB("teacher-a", null);

        CreateAssignmentResponse response = service.create(teacherOfA, null, groupRequest());

        assertThat(response.recipientCount()).isEqualTo(2);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AssignmentRecipient>> rows = ArgumentCaptor.forClass(List.class);
        verify(recipientRepository).saveAll(rows.capture());
        assertThat(rows.getValue()).extracting(AssignmentRecipient::getClassId).containsExactly("class-A", "class-B");
    }

    @Test
    void aClassATeacherAssignsThroughAGroupOfTheirClassOwnedBySomeoneElse() {
        groupSpanningAAndB("teacher-other", "class-A");

        assertThat(service.create(teacherOfA, null, groupRequest()).recipientCount()).isEqualTo(2);
    }

    @Test
    void aClassATeacherCannotAssignThroughSomeoneElsesGroupWithAClassBStudent() {
        groupSpanningAAndB("teacher-other", null);

        assertThatThrownBy(() -> service.create(teacherOfA, null, groupRequest()))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
        verify(assignmentRepository, never()).save(any(Assignment.class));
    }

    @Test
    void studentsModeStillChecksEveryRecipientClass() {
        groupSpanningAAndB("teacher-a", null);
        CreateAssignmentRequest request = new CreateAssignmentRequest("HW", List.of("quiz-1"), "students", null, null,
                List.of("s-a", "s-b"), null, null, null, null, null);

        assertThatThrownBy(() -> service.create(teacherOfA, null, request))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
    }

    @Test
    void aClassBTeacherReadsTheGroupAssignmentAndReviewsOnlyClassBStudents() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-ab");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-A");
        assignment.setAssignedBy("teacher-a");
        assignment.setRecipientMode("group");
        when(assignmentService.findByTenantIdAndId("tenant-a", "assignment-ab")).thenReturn(Optional.of(assignment));
        when(recipientRepository.findRecipientClassIds("tenant-a", "assignment-ab")).thenReturn(List.of("class-A", "class-B"));
        AssignmentRecipient rowA = new AssignmentRecipient();
        rowA.setClassId("class-A");
        AssignmentRecipient rowB = new AssignmentRecipient();
        rowB.setClassId("class-B");
        when(recipientRepository.findFirstByTenantIdAndAssignmentIdAndStudentId("tenant-a", "assignment-ab", "s-a"))
                .thenReturn(Optional.of(rowA));
        when(recipientRepository.findFirstByTenantIdAndAssignmentIdAndStudentId("tenant-a", "assignment-ab", "s-b"))
                .thenReturn(Optional.of(rowB));
        var teacherOfC = new com.erg.ergspringboot.platform.security.UserAccessContext(
                "teacher-c", "tenant-a", List.of("school-1"), List.of("class-C"), null, null);

        assertThat(policy.readableAssignment("tenant-a", "assignment-ab", teacherOfB)).isSameAs(assignment);
        policy.ensureReviewScope(assignment, "s-b", teacherOfB);
        assertThatThrownBy(() -> policy.ensureReviewScope(assignment, "s-a", teacherOfB))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
        assertThatThrownBy(() -> policy.readableAssignment("tenant-a", "assignment-ab", teacherOfC))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
        // The author keeps grading every member of their own group.
        policy.ensureReviewScope(assignment, "s-b", teacherOfA);
    }

    @Test
    void deleteWithPurgeDropsTheAttemptsThenTheAssignment() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-9");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-1");
        when(assignmentRepository.findById("assignment-9")).thenReturn(Optional.of(assignment));
        var attempts = org.mockito.Mockito.mock(com.erg.ergspringboot.lms.persistence.AttemptRepository.class);
        when(attempts.existsByTenantIdAndAssignmentId("tenant-a", "assignment-9")).thenReturn(true);
        service.setAttemptRepository(attempts);

        service.delete(admin, "assignment-9", true);

        var order = org.mockito.Mockito.inOrder(attempts, assignmentRepository);
        order.verify(attempts).deleteAllOfAssignment("tenant-a", "assignment-9");
        order.verify(assignmentRepository).delete(assignment);
    }

    @Test
    void createRejectsRecipientsOutsideTheCallerScope() {
        when(studentRepository.findByTenantIdAndAcademicClassIdOrderByFullNameAsc("tenant-a", "class-9a2"))
                .thenReturn(List.of(student("s1", "class-9a2")));
        var otherTeacher = new com.erg.ergspringboot.platform.security.UserAccessContext(
                "teacher-6a1", "tenant-a", List.of("school-1"), List.of("class-6a1"), null, null);
        CreateAssignmentRequest request = new CreateAssignmentRequest(
                "Homework", List.of("quiz-1"), "class", "class-9a2", null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(otherTeacher, null, request))
                .isInstanceOf(com.erg.ergspringboot.exception.ForbiddenException.class);
        verify(assignmentRepository, never()).save(any(Assignment.class));
    }

    @Test
    void updateRejectsUnknownAssignmentStatus() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-1");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-1");
        when(assignmentRepository.findById("assignment-1")).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.updateAssignment(admin, "assignment-1",
                new com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest(
                        null, null, null, null, null, null, "foo", null)))
                .isInstanceOf(BadRequestException.class);
        verify(assignmentRepository, never()).save(any(Assignment.class));
    }

    @Test
    void endNowSetsTheDeadlineToServerTimeAndEndsRunningAttemptsButAPlainDeadlineDoesNot() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-1");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-1");
        when(assignmentRepository.findById("assignment-1")).thenReturn(Optional.of(assignment));
        var expiry = org.mockito.Mockito.mock(com.erg.ergspringboot.lms.persistence.AttemptExpiryRepository.class);
        service.setAttemptExpiry(expiry);
        var tomorrow = java.time.OffsetDateTime.now().plusDays(1);

        service.updateAssignment(admin, "assignment-1",
                new com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest(
                        null, null, tomorrow, null, null, null, null, null, null, null));
        org.mockito.Mockito.verifyNoInteractions(expiry);

        service.updateAssignment(admin, "assignment-1",
                new com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest(
                        null, null, tomorrow, null, null, null, null, null, null, true));
        assertThat(assignment.getDueAt()).isBeforeOrEqualTo(java.time.OffsetDateTime.now());
        verify(expiry).endRunningAttempts("tenant-a", "assignment-1", assignment.getDueAt().toString());
    }

    @Test
    void updateAcceptsMinutesFromZeroTo240AndRefusesTheRest() {
        Assignment assignment = classOneAssignment();
        assignment.setMaxDurationMinutes(45);

        for (int minutes : new int[] {-1, 241}) {
            assertThatThrownBy(() -> service.updateAssignment(admin, "assignment-1", timing(null, minutes)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessage("Thời gian làm bài phải từ 0 đến 240 phút.");
        }
        assertThat(assignment.getMaxDurationMinutes()).isEqualTo(45);
        verify(assignmentRepository, never()).save(any(Assignment.class));

        for (int minutes : new int[] {0, 240}) {
            service.updateAssignment(admin, "assignment-1", timing(null, minutes));
            assertThat(assignment.getMaxDurationMinutes()).isEqualTo(minutes);
        }
    }

    @Test
    void updateKeepsTheTimingFieldThatWasNotSent() {
        Assignment assignment = classOneAssignment();
        var due = java.time.OffsetDateTime.now().plusDays(1);
        assignment.setDueAt(due);
        assignment.setMaxDurationMinutes(45);

        service.updateAssignment(admin, "assignment-1", timing(due.plusHours(2), null));
        assertThat(assignment.getMaxDurationMinutes()).isEqualTo(45);

        service.updateAssignment(admin, "assignment-1", timing(null, 60));
        assertThat(assignment.getDueAt()).isEqualTo(due.plusHours(2));
    }

    private Assignment classOneAssignment() {
        Assignment assignment = new Assignment();
        assignment.setId("assignment-1");
        assignment.setTenantId("tenant-a");
        assignment.setAcademicClassId("class-1");
        when(assignmentRepository.findById("assignment-1")).thenReturn(Optional.of(assignment));
        return assignment;
    }

    private static com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest timing(
            java.time.OffsetDateTime dueAt, Integer minutes) {
        return new com.erg.ergspringboot.common.request.quiz.AssignmentRequests.UpdateAssignmentRequest(
                null, null, dueAt, null, minutes, null, null, null, null, null);
    }
}
