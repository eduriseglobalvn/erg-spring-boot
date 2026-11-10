package com.erg.ergspringboot.lcms.quiz.sharing;

import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.exception.ResourceNotFoundException;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.QuizRepository;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import java.util.Locale;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sharing is separate from the lifecycle: a teacher publishes their own quiz so they can assign it, yet only they
 * see it until they propose it and an admin (a curator) approves it for the whole tenant.
 */
@Service
public class QuizSharingService {

    public static final String PRIVATE = "PRIVATE";
    public static final String PENDING = "PENDING";
    public static final String SHARED = "SHARED";
    public static final String REJECTED = "REJECTED";

    /** Who reviews proposals and may change any quiz; teachers hold only lms.exercise.*. */
    private static final String[] CURATOR = {"lms.quiz.publish", "content.manage", "content.lifecycle.approve", "*"};

    private final QuizRepository quizzes;
    private final MethodAuthorizationEvaluator authorization;

    public QuizSharingService(QuizRepository quizzes, MethodAuthorizationEvaluator authorization) {
        this.quizzes = quizzes;
        this.authorization = authorization;
    }

    public record SharingResponse(String quizId, String sharing, String note) {}

    public boolean isCurator() {
        return authorization.isAllowedAny(SecurityContextHolder.getContext().getAuthentication(), CURATOR);
    }

    /** Shared quizzes for everyone, your own in any state, and proposals for the curators who review them. */
    public static boolean visible(String sharing, String ownerUserId, String viewerUserId, boolean curator) {
        String state = normalize(sharing);
        if (SHARED.equals(state)) return true;
        if (viewerUserId != null && viewerUserId.equals(ownerUserId)) return true;
        return curator && PENDING.equals(state);
    }

    /** A quiz made by a teacher starts private; one made by a curator is shared as before. */
    @Transactional("postgresTransactionManager")
    public void onCreated(String tenantId, String quizId) {
        if (isCurator()) return;
        Quiz quiz = load(tenantId, quizId);
        quiz.setSharing(PRIVATE);
        quizzes.save(quiz);
    }

    /** Edit, publish or delete: a curator any quiz; a teacher only their own, and not once it is shared or proposed. */
    public void requireEditable(String tenantId, String userId, String quizId) {
        if (isCurator()) return;
        Quiz quiz = load(tenantId, quizId);
        if (userId == null || !userId.equals(quiz.getOwnerUserId())) {
            throw new ForbiddenException("this quiz belongs to someone else");
        }
        String state = normalize(quiz.getSharing());
        if (SHARED.equals(state) || PENDING.equals(state)) {
            throw new ForbiddenException("a shared or proposed quiz can only be changed by an admin");
        }
    }

    /** Assigning: the quiz must be one the assigner can see. */
    public void requireVisible(String tenantId, String userId, String quizId) {
        Quiz quiz = load(tenantId, quizId);
        if (!visible(quiz.getSharing(), quiz.getOwnerUserId(), userId, isCurator())) {
            throw new ForbiddenException("this quiz is private to another teacher");
        }
    }

    @Transactional("postgresTransactionManager")
    @CacheEvict(cacheNames = {"lcmsQuizWorkspace", "lcmsQuestionBankWorkspace"}, allEntries = true)
    public SharingResponse propose(String tenantId, String userId, String quizId) {
        Quiz quiz = load(tenantId, quizId);
        if (userId == null || !userId.equals(quiz.getOwnerUserId())) {
            throw new ForbiddenException("only the quiz owner can propose it");
        }
        String state = normalize(quiz.getSharing());
        if (!PRIVATE.equals(state) && !REJECTED.equals(state)) {
            throw new BadRequestException("quiz is already " + state.toLowerCase(Locale.ROOT));
        }
        if (quiz.getCurrentVersionId() == null || !"published".equalsIgnoreCase(quiz.getStatus())) {
            throw new BadRequestException("publish the quiz before proposing it");
        }
        return save(quiz, PENDING, null);
    }

    @Transactional("postgresTransactionManager")
    @CacheEvict(cacheNames = {"lcmsQuizWorkspace", "lcmsQuestionBankWorkspace"}, allEntries = true)
    public SharingResponse review(String tenantId, String quizId, boolean approve, String reason) {
        if (!isCurator()) throw new ForbiddenException("only an admin can review a proposed quiz");
        Quiz quiz = load(tenantId, quizId);
        if (!PENDING.equals(normalize(quiz.getSharing()))) throw new BadRequestException("quiz is not waiting for review");
        String note = reason == null || reason.isBlank() ? null : reason.trim();
        if (!approve && note == null) throw new BadRequestException("a reason is required to reject a quiz");
        return save(quiz, approve ? SHARED : REJECTED, approve ? null : note);
    }

    private SharingResponse save(Quiz quiz, String state, String note) {
        quiz.setSharing(state);
        quiz.setSharingNote(note);
        quizzes.save(quiz);
        return new SharingResponse(quiz.getId(), state, note);
    }

    private Quiz load(String tenantId, String quizId) {
        return quizzes.findByIdAndTenantId(quizId, tenantId)
                .filter(quiz -> quiz.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("quiz not found"));
    }

    static String normalize(String sharing) {
        return sharing == null || sharing.isBlank() ? SHARED : sharing.trim().toUpperCase(Locale.ROOT);
    }
}
