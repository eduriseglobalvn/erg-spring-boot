package com.erg.ergspringboot.lcms.quiz.authoring;

import com.erg.ergspringboot.common.request.quiz.QuizAuthoringRequests.CreateQuizRequest;
import com.erg.ergspringboot.common.request.quiz.QuizAuthoringRequests.UpdateQuizRequest;
import com.erg.ergspringboot.common.response.quiz.QuizAuthoringResponses.CreateQuizResponse;
import com.erg.ergspringboot.common.response.quiz.QuizAuthoringResponses.DeleteQuizResponse;
import com.erg.ergspringboot.common.response.quiz.QuizAuthoringResponses.UpdateQuizResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.lcms.persistence.quiz.authoring.QuizDraft;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuizRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.authoring.QuizDraftRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import com.erg.ergspringboot.lcms.internal.quiz.assessment.AssessmentCurriculumBridge;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quiz creation (spec §4.2). Creates the quiz identity row plus an empty mutable draft in one
 * transaction. Create is idempotent on {@code X-Idempotency-Key} so a retried POST returns the same
 * quiz/draft instead of duplicating.
 */
@Service
@Transactional(value = "postgresTransactionManager")
public class QuizAuthoringService {

    private static final String PORTAL_LCMS = "lcms";
    private static final int MAX_COLLECTION_LABEL_LENGTH = 120;
    private static final String STATUS_DRAFT = "draft";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_TITLE_LENGTH = 255; // lms_quizzes.title varchar(255)

    private final UserRepository userRepository;
    private final QuizRepository quizRepository;
    private final QuizDraftRepository quizDraftRepository;
    private final QuizQuestionLinkService quizQuestionLinkService;
    private final AssessmentCurriculumBridge assessmentCurriculumBridge;
    private final QuizVersionRepository quizVersionRepository;

    public QuizAuthoringService(
            UserRepository userRepository,
            QuizRepository quizRepository,
            QuizDraftRepository quizDraftRepository,
            QuizQuestionLinkService quizQuestionLinkService,
            AssessmentCurriculumBridge assessmentCurriculumBridge,
            QuizVersionRepository quizVersionRepository
    ) {
        this.quizVersionRepository = quizVersionRepository;
        this.userRepository = userRepository;
        this.quizRepository = quizRepository;
        this.quizDraftRepository = quizDraftRepository;
        this.quizQuestionLinkService = quizQuestionLinkService;
        this.assessmentCurriculumBridge = assessmentCurriculumBridge;
    }

    @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace"}, allEntries = true)
    public CreateQuizResponse create(String tenantId, String userId, String idempotencyKey, CreateQuizRequest request) {
        String title = request == null ? null : request.title();
        if (title == null || title.isBlank()) {
            throw new BadRequestException("title is required");
        }
        String authorUserId = requireAuthorUser(tenantId, userId);
        String key = blankToNull(idempotencyKey);
        if (key != null) {
            var existing = quizRepository.findByTenantIdAndIdempotencyKey(tenantId, key);
            if (existing.isPresent()) {
                Quiz quiz = existing.get();
                return new CreateQuizResponse(quiz.getId(), quiz.getLatestDraftId(), currentDocVersion(quiz, tenantId));
            }
        }
        boolean offCurriculum = Boolean.TRUE.equals(request.offCurriculum());
        if (offCurriculum && (blankToNull(request.subjectId()) != null || blankToNull(request.levelId()) != null
                || blankToNull(request.categoryId()) != null)) {
            throw new BadRequestException("Bài tập ngoài KCT không gắn môn, cấp độ hay chủ đề.");
        }
        String collectionLabel = offCurriculum ? blankToNull(request.collectionLabel()) : null;
        if (collectionLabel != null && collectionLabel.length() > MAX_COLLECTION_LABEL_LENGTH) {
            throw new BadRequestException("collectionLabel must be at most " + MAX_COLLECTION_LABEL_LENGTH + " characters");
        }
        assessmentCurriculumBridge.validateQuizPlacement(
                tenantId,
                request.subjectId(),
                request.levelId(),
                request.categoryId()
        );

        Quiz quiz = new Quiz();
        quiz.setTenantId(tenantId);
        quiz.setPortal(PORTAL_LCMS);
        quiz.setTitle(title.trim());
        quiz.setSubtitle(blankToNull(request.subtitle()));
        quiz.setKind(normalizedKind(request.kind()));
        quiz.setSubjectId(blankToNull(request.subjectId()));
        quiz.setLevelId(blankToNull(request.levelId()));
        quiz.setCategoryId(blankToNull(request.categoryId()));
        quiz.setOffCurriculum(offCurriculum);
        quiz.setCollectionLabel(collectionLabel);
        quiz.setQuestionIds(cleanQuestionIds(request.questionIds()));
        quiz.setStatus(STATUS_DRAFT);
        quiz.setVersion(0);
        quiz.setSchemaVersion(SCHEMA_VERSION);
        quiz.setOwnerUserId(authorUserId);
        quiz.setIdempotencyKey(key);
        Quiz savedQuiz = quizRepository.save(quiz);

        QuizDraft draft = new QuizDraft();
        draft.setQuizId(savedQuiz.getId());
        draft.setTenantId(tenantId);
        Map<String, Object> source = publishedSnapshot(tenantId, authorUserId, request.sourceQuizId());
        draft.setSettings(asMap(source.get("settings")));
        draft.setPlayerTemplate(asMap(source.get("playerTemplate")));
        draft.setTree(source.containsKey("tree") ? source.get("tree") : java.util.List.of());
        draft.setSchemaVersion(SCHEMA_VERSION);
        draft.setDocVersion(0L);
        draft.setUpdatedBy(authorUserId);
        QuizDraft savedDraft = quizDraftRepository.save(draft);

        savedQuiz.setLatestDraftId(savedDraft.getId());
        savedQuiz.setQuestionIds(quizQuestionLinkService.syncManualQuestionIds(tenantId, savedQuiz.getId(), savedQuiz.getQuestionIds()));
        quizRepository.save(savedQuiz);

        return new CreateQuizResponse(savedQuiz.getId(), savedDraft.getId(), savedDraft.getDocVersion());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    /** What the published version of `sourceQuizId` was authored from; empty when no source is named. Unfinished draft edits are never copied. */
    private Map<String, Object> publishedSnapshot(String tenantId, String userId, String sourceQuizId) {
        if (sourceQuizId == null || sourceQuizId.isBlank()) return Map.of();
        // another teacher's quiz is not visible to this one, so it is reported as missing
        if (quizVersionRepository.countTeacherQuizzesNotOwnedBy(tenantId, List.of(sourceQuizId), userId) > 0) {
            throw new ResourceNotFoundException("quiz not found");
        }
        Map<String, Object> snapshot = quizVersionRepository.findByQuizIdAndTenantIdAndIsActiveTrue(sourceQuizId, tenantId)
                .orElseThrow(() -> new BadRequestException("Bài gốc chưa xuất bản nên chưa sao chép được."))
                .getAuthoringSnapshot();
        return snapshot == null ? Map.of() : snapshot;
    }

    @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace", "quizRuntimePackage", "quizStartInfo"}, allEntries = true)
    public DeleteQuizResponse delete(String tenantId, String quizId) {
        Quiz quiz = quizRepository.findByIdAndTenantId(quizId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("quiz not found"));
        if (quiz.getDeletedAt() == null) {
            quiz.setDeletedAt(OffsetDateTime.now());
            quiz.setStatus("deleted");
            quizRepository.save(quiz);
        }
        return new DeleteQuizResponse(quiz.getId(), true);
    }

    @CacheEvict(cacheNames = {"lcmsQuestionBankWorkspace", "lcmsQuizWorkspace", "quizRuntimePackage", "quizStartInfo"}, allEntries = true)
    public UpdateQuizResponse update(String tenantId, String quizId, UpdateQuizRequest request) {
        String title = request == null || request.title() == null ? null : request.title().trim();
        String kind = request == null ? null : request.kind();
        if (title == null && kind == null) {
            throw new BadRequestException("title or kind is required");
        }
        if (title != null && title.isEmpty()) {
            throw new BadRequestException("title must not be blank");
        }
        if (title != null && title.length() > MAX_TITLE_LENGTH) {
            throw new BadRequestException("title must be at most " + MAX_TITLE_LENGTH + " characters");
        }
        if (kind != null && kind.isBlank()) { // normalizedKind defaults blank to "train"; on update it is an error
            throw new BadRequestException("kind must be 'train' or 'test'");
        }
        String normalizedKind = kind == null ? null : normalizedKind(kind);
        Quiz quiz = quizRepository.findByIdAndTenantId(quizId, tenantId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("quiz not found"));
        if (title != null) {
            quiz.setTitle(title);
        }
        if (normalizedKind != null) {
            quiz.setKind(normalizedKind);
        }
        Quiz saved = quizRepository.saveAndFlush(quiz);
        return new UpdateQuizResponse(saved.getId(), saved.getTitle(), saved.getKind(), saved.getUpdatedAt());
    }

    private long currentDocVersion(Quiz quiz, String tenantId) {
        if (quiz.getLatestDraftId() == null) {
            return 0L;
        }
        return quizDraftRepository.findByIdAndTenantId(quiz.getLatestDraftId(), tenantId)
                .map(QuizDraft::getDocVersion)
                .orElse(0L);
    }

    private String normalizedKind(String kind) {
        String value = blankToNull(kind);
        if (value == null) {
            return "train";
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        if (!normalized.equals("train") && !normalized.equals("test")) {
            throw new BadRequestException("kind must be 'train' or 'test'");
        }
        return normalized;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String requireAuthorUser(String tenantId, String userId) {
        String authorUserId = blankToNull(userId);
        if (authorUserId == null) {
            throw new BadRequestException("author user is required");
        }
        if (userRepository.findByIdAndTenantId(authorUserId, tenantId).isEmpty()) {
            throw new BadRequestException("author user not found in tenant");
        }
        return authorUserId;
    }

    private List<String> cleanQuestionIds(List<String> questionIds) {
        if (questionIds == null) {
            return List.of();
        }
        return questionIds.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }
}
