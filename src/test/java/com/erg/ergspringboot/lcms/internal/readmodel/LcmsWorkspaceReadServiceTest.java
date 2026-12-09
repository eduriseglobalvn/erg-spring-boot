package com.erg.ergspringboot.lcms.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.AccessManagementWorkspaceResponse;
import com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankWorkspaceResponse;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.UserAccessRowProjection;
import com.erg.ergspringboot.users.persistence.UserEffectivePermissionProjection;
import com.erg.ergspringboot.users.persistence.authorization.RoleRepository;
import com.erg.ergspringboot.users.persistence.authorization.projection.RoleOptionProjection;
import com.erg.ergspringboot.curriculum.persistence.CurriculumLevelRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumSubjectRepository;
import com.erg.ergspringboot.curriculum.persistence.CurriculumTopicRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuestionRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuizQuestionRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.authoring.QuizDraftRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuizRepository;
import com.erg.ergspringboot.curriculum.persistence.projection.QuestionBankOptionProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuestionProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionUsageCountProjection;
import com.erg.ergspringboot.lcms.persistence.LcmsAccessReadRepository;
import com.erg.ergspringboot.users.persistence.organization.projection.ScopeOptionProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuestionChoice;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class LcmsWorkspaceReadServiceTest {

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private CurriculumSubjectRepository subjectRepository;

    @Mock
    private CurriculumLevelRepository levelRepository;

    @Mock
    private CurriculumTopicRepository topicRepository;

    @Mock
    private QuizRepository quizRepository;

    @Mock
    private QuizQuestionRepository quizQuestionRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private LcmsAccessReadRepository accessReads;

    @Mock
    private QuizDraftRepository quizDraftRepository;

    private LcmsWorkspaceReadService service;

    @BeforeEach
    void setUp() {
        service = new LcmsWorkspaceReadService(
                questionRepository,
                subjectRepository,
                levelRepository,
                topicRepository,
                quizRepository,
                quizQuestionRepository,
                userRepository,
                roleRepository,
                accessReads,
                quizDraftRepository
        );
    }

    @Test
    void quizDurationComesFromTheDraftTimeLimit() {
        assertThat(LcmsWorkspaceResponseMapper.durationLabel(
                Map.of("settings", Map.of("enableTimeLimit", true, "timeLimit", "15:00")), 3, "train")).isEqualTo("15 phút");
        assertThat(LcmsWorkspaceResponseMapper.durationLabel(
                Map.of("settings", Map.of("enableTimeLimit", false, "timeLimit", "15:00")), 3, "train")).isEqualTo("Không giới hạn");
        assertThat(LcmsWorkspaceResponseMapper.durationLabel(
                Map.of("settings", Map.of("enableTimeLimit", true, "timeLimit", "bad")), 3, "train")).isEqualTo("Không giới hạn");
        assertThat(LcmsWorkspaceResponseMapper.durationLabel(null, 3, "train")).isEqualTo("9 phút");
    }

    @Test
    void serviceIsReadOnly() {
        Transactional transactional = LcmsWorkspaceReadService.class.getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isTrue();
    }

    @Test
    void questionBankWorkspaceMapsRepositoryProjectionsAndClampsPageSize() {
        PageRequest pageRequest = PageRequest.of(2, 50);
        when(questionRepository.findQuestionBankQuestions(
                "tenant-a",
                "algebra",
                "math",
                null,
                null,
                "active",
                pageRequest
        )).thenReturn(new PageImpl<>(
                List.of(new QuestionBankQuestionProjection(
                        "q-1",
                        null,
                        "math",
                        "Toan",
                        null,
                        null,
                        null,
                        null,
                        "Quadratic equation",
                        "Solve quadratic equations",
                        "single_choice",
                        "core",
                        "active",
                        List.of("math", "algebra"),
                        List.of(new QuestionChoice("a", "x = 1", true)),
                        "x = 1",
                        82.0,
                        2,
                        4,
                        null,
                        null
                )),
                pageRequest,
                101
        ));
        when(subjectRepository.findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500)))
                .thenReturn(List.of(new QuestionBankOptionProjection("math", "Toan", null, null, "Toan")));
        when(levelRepository.findAssessmentOptions("tenant-a", "math", "active", PageRequest.of(0, 500)))
                .thenReturn(List.of(new QuestionBankOptionProjection("level-1", "Grade 10", "math", null, "Grade 10")));
        when(topicRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500)))
                .thenReturn(List.of(new QuestionBankOptionProjection("topic-1", "Polynomial", null, "level-1", "Polynomial")));
        when(quizRepository.findQuestionBankQuizOptions("tenant-a", "algebra", "math", null, null, "active", "test", null, PageRequest.of(0, 201)))
                .thenReturn(List.of(new QuestionBankQuizOptionProjection(
                        "quiz-1",
                        "Midterm",
                        "active",
                        "test",
                        "math",
                        "level-1",
                        "topic-1",
                        List.of("q-1"),
                        "author-1",
                        null
                )));
        when(quizQuestionRepository.countUsageByQuestionIds("tenant-a", List.of("q-1")))
                .thenReturn(List.of(questionUsageCount("q-1", 3L)));
        when(questionRepository.countActiveByTopic("tenant-a", List.of("topic-1")))
                .thenReturn(List.<Object[]>of(new Object[] {"topic-1", 3L}));

        QuestionBankWorkspaceResponse response = service.questionBankWorkspace(
                " tenant-a ",
                " algebra ",
                " math ",
                null,
                null,
                " active ",
                " test ",
                null,
                2,
                500
        );

        assertThat(response.tenantId()).isEqualTo("tenant-a");
        assertThat(response.questions().page()).isEqualTo(2);
        assertThat(response.questions().size()).isEqualTo(50);
        assertThat(response.questions().totalItems()).isEqualTo(101);
        assertThat(response.questions().items()).hasSize(1);
        assertThat(response.questions().items().getFirst().title()).isEqualTo("Quadratic equation");
        assertThat(response.questions().items().getFirst().objective()).isEqualTo("Solve quadratic equations");
        assertThat(response.questions().items().getFirst().difficulty()).isEqualTo("core");
        assertThat(response.questions().items().getFirst().tags()).containsExactly("math", "algebra");
        assertThat(response.questions().items().getFirst().choices()).containsExactly(
                new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankChoiceResponse("a", "x = 1", true)
        );
        assertThat(response.questions().items().getFirst().answer()).isEqualTo("x = 1");
        assertThat(response.questions().items().getFirst().masteryRate()).isEqualTo(82.0);
        assertThat(response.questions().items().getFirst().usageCount()).isEqualTo(3L);
        assertThat(response.questions().items().getFirst().schoolsUsing()).isEqualTo(4);
        assertThat(response.questions().items().getFirst().scopeType()).isEqualTo("global");
        assertThat(response.questions().items().getFirst().scopeLabel()).isEqualTo("Toàn công ty");
        assertThat(response.questions().items().getFirst().subjectLabel()).isEqualTo("Toan");
        assertThat(response.questions().items().getFirst().gradeLabel()).isEqualTo("Toan");
        assertThat(response.questions().items().getFirst().recommendedCluster()).isEqualTo("ERG");
        assertThat(response.subjects()).containsExactly(new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankOptionResponse("math", "Toan", null, null, "Toan", "Toàn công ty", List.of(), null));
        assertThat(response.levels()).containsExactly(new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankOptionResponse("level-1", "Grade 10", "math", null, "Grade 10", "Toàn công ty", List.of("topic-1"), null));
        assertThat(response.topics()).containsExactly(new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankOptionResponse("topic-1", "Polynomial", null, "level-1", "Polynomial", "Toàn công ty", List.of(), 3));
        assertThat(response.quizzes()).containsExactly(new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.QuestionBankQuizOptionResponse(
                "quiz-1",
                "Midterm",
                "active",
                "test",
                "math",
                "level-1",
                "topic-1",
                List.of("q-1"),
                1,
                "5 phút",
                "Toàn công ty",
                "manual",
                "author-1",
                null,
                "author-1",
                false,
                false,
                null
        ));

        verify(questionRepository).findQuestionBankQuestions("tenant-a", "algebra", "math", null, null, "active", pageRequest);
        verify(questionRepository).countActiveByTopic("tenant-a", List.of("topic-1"));
        verify(subjectRepository).findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500));
        verify(levelRepository).findAssessmentOptions("tenant-a", "math", "active", PageRequest.of(0, 500));
        verify(topicRepository).findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500));
        verify(quizRepository).findQuestionBankQuizOptions("tenant-a", "algebra", "math", null, null, "active", "test", null, PageRequest.of(0, 201));
        verify(quizQuestionRepository).countUsageByQuestionIds("tenant-a", List.of("q-1"));
        verifyNoMoreInteractions(questionRepository, subjectRepository, levelRepository, topicRepository, quizRepository, quizQuestionRepository);
    }

    @Test
    void questionBankWorkspaceSkipsUsageCountBatchWhenQuestionPageIsEmpty() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(questionRepository.findQuestionBankQuestionsWithoutSearch(
                "tenant-a",
                null,
                null,
                null,
                null,
                pageRequest
        )).thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(subjectRepository.findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(levelRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(topicRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(quizRepository.findQuestionBankQuizOptionsWithoutStatusAndSearch("tenant-a", null, null, null, null, null, PageRequest.of(0, 201)))
                .thenReturn(List.of());

        QuestionBankWorkspaceResponse response = service.questionBankWorkspace(
                "tenant-a",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        assertThat(response.questions().items()).isEmpty();
        assertThat(response.questions().page()).isZero();
        assertThat(response.questions().size()).isEqualTo(20);
        verify(questionRepository).findQuestionBankQuestionsWithoutSearch("tenant-a", null, null, null, null, pageRequest);
        verify(subjectRepository).findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500));
        verify(levelRepository).findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500));
        verify(topicRepository).findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500));
        verify(quizRepository).findQuestionBankQuizOptionsWithoutStatusAndSearch("tenant-a", null, null, null, null, null, PageRequest.of(0, 201));
        verifyNoMoreInteractions(questionRepository, subjectRepository, levelRepository, topicRepository, quizRepository, quizQuestionRepository);
    }

    @Test
    void questionBankWorkspaceSkipsQuizzesWhenNotSelectedAndFlagsATruncatedList() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(questionRepository.findQuestionBankQuestionsWithoutSearch("tenant-a", null, null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(questionRepository.findQuestionBankQuestionsWithoutSearchSlim("tenant-a", null, null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(subjectRepository.findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(levelRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(topicRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());

        QuestionBankWorkspaceResponse skipped = service.questionBankWorkspace("tenant-a", null, null, null, null, null, null,
                null, null, null, new com.erg.ergspringboot.lcms.LcmsReadPort.QuestionBankReadOptions(false, false, null));

        assertThat(skipped.quizzes()).isEmpty();
        assertThat(skipped.quizzesTruncated()).isFalse();
        org.mockito.Mockito.verifyNoInteractions(quizRepository, quizDraftRepository);

        QuestionBankQuizOptionProjection quiz = new QuestionBankQuizOptionProjection("quiz-1", "Q", "active", "test", null, null,
                null, List.of(), "author-1", OffsetDateTime.parse("2026-01-01T00:00:00Z"), 0L, null, null, null);
        when(quizRepository.findQuestionBankQuizOptionsWithoutStatusAndSearch("tenant-a", null, null, null, null, null, PageRequest.of(0, 3)))
                .thenReturn(List.of(quiz, quiz, quiz));

        QuestionBankWorkspaceResponse truncated = service.questionBankWorkspace("tenant-a", null, null, null, null, null, null,
                null, null, null, new com.erg.ergspringboot.lcms.LcmsReadPort.QuestionBankReadOptions(true, true, 2));

        assertThat(truncated.quizzes()).hasSize(2);
        assertThat(truncated.quizzesTruncated()).isTrue();
    }

    @Test
    void fromQuizEditorIsLookedUpOnlyWhenSelectedAndMarksTheRowsTheEditorMirrored() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        QuestionBankQuestionProjection editor = row("q-editor");
        QuestionBankQuestionProjection bank = row("q-bank");
        when(questionRepository.findQuestionBankQuestionsWithoutSearchSlim("tenant-a", null, null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(editor, bank), pageRequest, 2));
        when(questionRepository.findQuizEditorSources("tenant-a", List.of("q-editor", "q-bank")))
                .thenReturn(List.<Object[]>of(new Object[] {"q-editor", "quiz-1", "slide-1"}));

        var notSelected = service.questionBankWorkspace("tenant-a", null, null, null, null, null, null, null, null, null,
                new com.erg.ergspringboot.lcms.LcmsReadPort.QuestionBankReadOptions(false, false, null));
        verify(questionRepository, org.mockito.Mockito.never()).findQuizEditorSources(any(), any());
        assertThat(notSelected.questions().items()).extracting(item -> item.fromQuizEditor()).containsExactly(false, false);

        var selected = service.questionBankWorkspace("tenant-a", null, null, null, null, null, null, null, null, null,
                new com.erg.ergspringboot.lcms.LcmsReadPort.QuestionBankReadOptions(false, false, null, true));
        assertThat(selected.questions().items()).extracting(item -> item.fromQuizEditor()).containsExactly(true, false);
        assertThat(selected.questions().items()).extracting(item -> item.sourceQuizId(), item -> item.sourceSlideId())
                .containsExactly(org.assertj.core.groups.Tuple.tuple("quiz-1", "slide-1"), org.assertj.core.groups.Tuple.tuple(null, null));
    }

    private static QuestionBankQuestionProjection row(String id) {
        return new QuestionBankQuestionProjection(id, null, "math", "Toan", "level-1", "Level 1", null, null, "Stem", null,
                "single_choice", "core", "ready", List.of(), List.of(), null, 0.0d, 0, 0, OffsetDateTime.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void aTeachersViewerIdReachesTheQuizQuerySoTheOwnerFilterRunsInSqlBeforeTheCap() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(questionRepository.findQuestionBankQuestionsWithoutSearch("tenant-a", null, null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(subjectRepository.findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(levelRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(topicRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(quizRepository.findQuestionBankQuizOptionsWithoutStatusAndSearch(
                "tenant-a", null, null, null, null, "teacher-1", PageRequest.of(0, 201))).thenReturn(List.of());

        service.questionBankWorkspace("tenant-a", null, null, null, null, null, null, null, null, null,
                com.erg.ergspringboot.lcms.LcmsReadPort.QuestionBankReadOptions.ALL, "teacher-1");

        verify(quizRepository).findQuestionBankQuizOptionsWithoutStatusAndSearch(
                "tenant-a", null, null, null, null, "teacher-1", PageRequest.of(0, 201));
    }

    @Test
    void theQuestionPageSkipsTheContentColumnWhenRuntimeQuestionIsNotSelected() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(questionRepository.findQuestionBankQuestionsWithoutSearchSlim("tenant-a", null, null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(questionRepository.findQuestionBankQuestionsSlim("tenant-a", "abc", null, null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(subjectRepository.findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(levelRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(topicRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        var options = new com.erg.ergspringboot.lcms.LcmsReadPort.QuestionBankReadOptions(false, false, null);

        service.questionBankWorkspace("tenant-a", null, null, null, null, null, null, null, null, null, options);
        service.questionBankWorkspace("tenant-a", "ABC", null, null, null, null, null, null, null, null, options);

        verify(questionRepository).findQuestionBankQuestionsWithoutSearchSlim("tenant-a", null, null, null, null, pageRequest);
        verify(questionRepository).findQuestionBankQuestionsSlim("tenant-a", "abc", null, null, null, null, pageRequest);
        verify(questionRepository, org.mockito.Mockito.never()).findQuestionBankQuestions(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void questionBankWorkspaceCanSkipQuestionPageForQuizBankReads() {
        when(subjectRepository.findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(levelRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(topicRepository.findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500))).thenReturn(List.of());
        when(quizRepository.findQuestionBankQuizOptionsWithoutStatusAndSearch("tenant-a", null, null, null, "train", null, PageRequest.of(0, 201)))
                .thenReturn(List.of(new QuestionBankQuizOptionProjection(
                        "quiz-1",
                        "Training quiz",
                        "draft",
                        "train",
                        "python",
                        "python-foundation",
                        "python-topic-1",
                        List.of("q-1", "q-2"),
                        "author-1",
                        null
                )));

        QuestionBankWorkspaceResponse response = service.questionBankWorkspace(
                "tenant-a",
                null,
                null,
                null,
                null,
                null,
                "train",
                false,
                0,
                50
        );

        assertThat(response.questions().items()).isEmpty();
        assertThat(response.questions().totalItems()).isZero();
        assertThat(response.quizzes()).hasSize(1);

        verify(subjectRepository).findAssessmentOptions("tenant-a", "active", PageRequest.of(0, 500));
        verify(levelRepository).findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500));
        verify(topicRepository).findAssessmentOptions("tenant-a", null, "active", PageRequest.of(0, 500));
        verify(quizRepository).findQuestionBankQuizOptionsWithoutStatusAndSearch("tenant-a", null, null, null, "train", null, PageRequest.of(0, 201));
        verifyNoMoreInteractions(questionRepository, subjectRepository, levelRepository, topicRepository, quizRepository, quizQuestionRepository);
    }

    @Test
    void accessManagementWorkspaceMapsUsersOptionsAndEffectivePermissionsWhenEnabled() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(accessReads.findRows("tenant-a", "vuong", "teacher", "active", pageRequest))
                .thenReturn(new PageImpl<>(
                        List.of(new UserAccessRowProjection(
                                "user-1",
                                "Vuong Tran",
                                "vuong@example.com",
                                "active",
                                2L,
                                1L,
                                OffsetDateTime.parse("2026-06-09T09:30:00Z")
                        )),
                        pageRequest,
                        1
                ));
        when(userRepository.findRoleEffectivePermissionsByUserIds(List.of("user-1")))
                .thenReturn(List.of(new UserEffectivePermissionProjection("user-1", "lms.scope.read", "role:teacher")));
        when(userRepository.findOverrideEffectivePermissionsByUserIds(List.of("user-1")))
                .thenReturn(List.of(new UserEffectivePermissionProjection("user-1", "rbac.permission.read", "override:grant")));
        when(roleRepository.findAccessManagementRoleOptions(PageRequest.of(0, 500)))
                .thenReturn(List.of(new RoleOptionProjection("role-1", "teacher")));
        when(accessReads.findScopeOptions("tenant-a", PageRequest.of(0, 500)))
                .thenReturn(List.of(new ScopeOptionProjection("unit-1", "Primary School", "school")));

        AccessManagementWorkspaceResponse response = service.accessManagementWorkspace(
                "tenant-a",
                "vuong",
                "teacher",
                "active",
                0,
                20,
                true
        );

        assertThat(response.tenantId()).isEqualTo("tenant-a");
        assertThat(response.users().items()).hasSize(1);
        assertThat(response.users().items().getFirst().userId()).isEqualTo("user-1");
        assertThat(response.users().items().getFirst().effectivePermissions()).containsExactly(
                new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.EffectivePermissionResponse("lms.scope.read", "role:teacher"),
                new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.EffectivePermissionResponse("rbac.permission.read", "override:grant")
        );
        assertThat(response.roleOptions()).containsExactly(
                new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.RoleOptionResponse("role-1", "teacher")
        );
        assertThat(response.scopeOptions()).containsExactly(
                new com.erg.ergspringboot.common.response.lcms.LcmsWorkspaceResponses.ScopeOptionResponse("unit-1", "Primary School", "school")
        );
        assertThat(response.effectivePermissionsIncluded()).isTrue();

        verify(accessReads).findRows("tenant-a", "vuong", "teacher", "active", pageRequest);
        verify(userRepository).findRoleEffectivePermissionsByUserIds(List.of("user-1"));
        verify(userRepository).findOverrideEffectivePermissionsByUserIds(List.of("user-1"));
        verify(roleRepository).findAccessManagementRoleOptions(PageRequest.of(0, 500));
        verify(accessReads).findScopeOptions("tenant-a", PageRequest.of(0, 500));
        verifyNoMoreInteractions(userRepository, roleRepository, accessReads);
    }

    @Test
    void accessManagementWorkspaceOmitsEffectivePermissionsWhenDisabled() {
        PageRequest pageRequest = PageRequest.of(1, 50);
        when(accessReads.findRows("tenant-a", null, null, null, pageRequest))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));
        when(roleRepository.findAccessManagementRoleOptions(PageRequest.of(0, 500))).thenReturn(List.of());
        when(accessReads.findScopeOptions("tenant-a", PageRequest.of(0, 500))).thenReturn(List.of());

        AccessManagementWorkspaceResponse response = service.accessManagementWorkspace(
                "tenant-a",
                null,
                null,
                null,
                1,
                500,
                false
        );

        assertThat(response.users().size()).isEqualTo(50);
        assertThat(response.effectivePermissionsIncluded()).isFalse();
        assertThat(response.users().items()).isEmpty();
        verify(accessReads).findRows("tenant-a", null, null, null, pageRequest);
        verify(roleRepository).findAccessManagementRoleOptions(PageRequest.of(0, 500));
        verify(accessReads).findScopeOptions("tenant-a", PageRequest.of(0, 500));
        verifyNoMoreInteractions(userRepository, roleRepository, accessReads);
    }

    private QuestionUsageCountProjection questionUsageCount(String questionId, Long usageCount) {
        return new QuestionUsageCountProjection() {
            @Override
            public String getQuestionId() {
                return questionId;
            }

            @Override
            public Long getUsageCount() {
                return usageCount;
            }
        };
    }
}

