package com.erg.ergspringboot.lms.internal.attempt;

import com.erg.ergspringboot.lms.internal.activity.HomeActivityRollup;
import com.erg.ergspringboot.lms.internal.core.LmsAttemptService;
import com.erg.ergspringboot.lms.internal.core.LmsQuizService;
import com.erg.ergspringboot.lms.internal.core.LmsStudentService;
import com.erg.ergspringboot.common.dto.lms.LmsRuntimeDtos.*;
import com.erg.ergspringboot.exception.*;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy;
import com.erg.ergspringboot.lms.LmsAssignmentAccessPolicy.AssignedQuiz;
import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.LmsResultRelease;
import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.QuizStartInfo;
import com.erg.ergspringboot.lms.SelfPracticeParts;
import com.erg.ergspringboot.lms.persistence.*;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.*;
import com.erg.ergspringboot.lms.persistence.AttemptAnswer;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizPackage;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.platform.security.AuthenticatedTenant;
import com.erg.ergspringboot.lms.internal.quiz.runtime.*;
import com.erg.ergspringboot.platform.sync.LmsSyncOperationService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Transactional attempt command boundary. It owns idempotency, attempt rules and grading orchestration. */
@Service
public class LmsAttemptUseCase {
    private static final int MAX_DRAFT_ANSWERS = 500; // bounds one draft write; a quiz has far fewer questions
    private static final Logger log = LoggerFactory.getLogger(LmsAttemptUseCase.class);
    private final LmsAssignmentAccessPolicy policy;
    private final LmsQuizService quizzes;
    private final LmsAttemptService attempts;
    private final QuizRuntimePackageService packages;
    private final QuizAttemptGradingService grading;
    private final AttemptEventRecorder events;
    private final MeterRegistry meterRegistry;
    private final Clock clock;
    private final LmsSyncOperationService sync;
    private final AttemptDeadlinePolicy deadlines;
    private final AttemptFactory factory;
    private final AttemptProgressProjector progress;
    private final AttemptCompletionEffects effects;
    private TransactionTemplate submitTx; // null in explicit wiring: submit then runs in the caller's transaction
    private AssignmentProgressRealtimeChannel live;
    private HomeActivityRollup homeActivity;

    @Autowired
    public LmsAttemptUseCase(LmsAssignmentAccessPolicy policy, LmsQuizService quizzes, LmsAttemptService attempts,
            LmsStudentService students, QuizRuntimePackageService packages, QuizAttemptGradingService grading,
            AttemptEventRecorder events, LmsReadCacheInvalidator caches, ObjectProvider<MeterRegistry> meterRegistry,
            ObjectProvider<LmsSyncOperationService> sync, ApplicationEventPublisher publisher,
            @Value("${erg.lms.attempt.submit-grace-seconds:90}") long submitGraceSeconds) {
        this(policy, quizzes, attempts, students, packages, grading, events, caches,
                meterRegistry.getIfAvailable(), sync.getIfAvailable(), publisher, Clock.systemUTC(),
                Duration.ofSeconds(Math.max(0, submitGraceSeconds)));
    }

    /** Explicit wiring (deterministic clock / grace) for contract tests and replay tooling. */
    public LmsAttemptUseCase(LmsAssignmentAccessPolicy policy, LmsQuizService quizzes, LmsAttemptService attempts,
            LmsStudentService students, QuizRuntimePackageService packages, QuizAttemptGradingService grading,
            AttemptEventRecorder events, LmsReadCacheInvalidator caches, MeterRegistry meterRegistry,
            LmsSyncOperationService sync, ApplicationEventPublisher publisher, Clock clock, Duration submitGrace) {
        this.policy = policy; this.quizzes = quizzes; this.attempts = attempts;
        this.packages = packages; this.grading = grading; this.events = events;
        this.meterRegistry = meterRegistry;
        this.sync = sync;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.deadlines = new AttemptDeadlinePolicy(submitGrace);
        this.factory = new AttemptFactory(deadlines);
        this.progress = new AttemptProgressProjector(policy.identities(), students, packages, grading);
        this.effects = new AttemptCompletionEffects(events, progress, caches, publisher);
    }

    /** Required: without it submit would silently run with no transaction (only hand-wired test fixtures skip it). */
    @Autowired
    public void setTransactionManager(@Qualifier("postgresTransactionManager") PlatformTransactionManager manager) {
        this.submitTx = new TransactionTemplate(manager);
    }

    /** Optional: the teacher's live progress view; hand-wired test fixtures leave it out. */
    @Autowired(required = false)
    void setLiveProgress(AssignmentProgressRealtimeChannel live) {
        this.live = live;
    }

    /** Optional: the home page activity rollup; hand-wired test fixtures leave it out. */
    @Autowired(required = false)
    void setHomeActivity(HomeActivityRollup homeActivity) {
        this.homeActivity = homeActivity;
    }

    /** Optional: which class caches a group hand-in clears; hand-wired test fixtures leave it out. */
    @Autowired(required = false)
    void setEnrollments(com.erg.ergspringboot.lms.persistence.StudentEnrollmentRepository enrollments) {
        effects.setEnrollments(enrollments);
    }

    private void liveChanged(Attempt saved) {
        if (live != null) live.attemptChanged(saved);
    }

    @Transactional("postgresTransactionManager")
    public AttemptResponse start(String studentId, StartAttemptRequest request, String idempotencyKey,
            UserAccessContext access) {
        String tenant = tenant(access.tenantId());
        if (blank(request.assignmentId()) == null) {
            if (request.part() != null && request.part() < 1) throw new BadRequestException("self-practice part does not exist");
            request = new StartAttemptRequest(null, request.quizId(), request.packageId(), request.packageHash(),
                    request.part() == null ? 1 : request.part());
        }
        Student learner = policy.learner(tenant, studentId).orElse(null);
        Assignment assignment;
        AssignedQuiz assignedQuiz;
        if (request.assignmentId() == null) {
            // Self-practice: no assignment, only a system-bank quiz of the learner's class curriculum (BUG-035).
            if (learner == null || !policy.selfPracticeQuizIds(tenant, learner).contains(request.quizId())) {
                throw new BadRequestException("quiz is not open for self-practice");
            }
            assignment = practiceAssignment(tenant, request.quizId(), learner.getAcademicClassId());
            assignedQuiz = new AssignedQuiz(request.quizId(), null);
        } else {
            assignment = policy.assignment(tenant, request.assignmentId());
            assignedQuiz = policy.assignedQuiz(assignment, request.quizId())
                    .orElseThrow(() -> new BadRequestException("assignment does not include quiz"));
            // Recipient membership (not the primary class of a multi-class assignment) authorizes a learner.
            if (!policy.isRecipient(assignment, learner, studentId)) throw new BadRequestException("student is not assigned");
            if (!LmsStatePolicy.assignmentIsVisible(assignment.getStatus())) throw new BadRequestException("assignment is not open");
        }
        String persistedStudent = learner == null ? studentId : learner.getId();
        OffsetDateTime now = now();
        String key = blank(idempotencyKey);
        attempts.lockStart(tenant, request.assignmentId(), request.quizId(), persistedStudent);
        if (key != null) {
            Optional<Attempt> existing = attempts.findByStartIdempotencyKey(tenant, request.assignmentId(), request.quizId(), persistedStudent, key);
            if (existing.isPresent()) return AttemptResponses.held(AttemptResponses.of(existing.get()), heldUntil(assignment));
        }
        Optional<Attempt> inProgress = attempts.findInProgress(tenant, request.assignmentId(), request.quizId(), persistedStudent);
        LmsSyncOperationService.Receipt receipt = reserve(tenant, persistedStudent, key, "quiz.attempt.start",
                request.assignmentId() + ":" + request.quizId() + ":" + persistedStudent, request, null);
        if (receipt != null && receipt.replayed()) return sync.result(receipt, AttemptResponse.class);
        if (inProgress.isPresent() && request.assignmentId() == null && practicePart(inProgress.get()) != request.part().intValue()) {
            // One open self-practice attempt per quiz: starting another part hands in the one left open.
            autoClose(inProgress.get(), assignment, tenant, now);
            inProgress = Optional.empty();
        }
        if (inProgress.isPresent() && deadlines.isExpired(inProgress.get(), assignment, now)) {
            Attempt closed = autoClose(inProgress.get(), assignment, tenant, now);
            if (deadlines.isPastDue(assignment, now)) {
                // Return the closed attempt instead of throwing: an exception would roll the auto-close back.
                effects.evictReads(tenant, closed, assignment, studentId);
                AttemptResponse result = AttemptResponses.of(closed);
                complete(receipt, result, version(closed));
                return AttemptResponses.held(result, heldUntil(assignment));
            }
            inProgress = Optional.empty();
        }
        if (inProgress.isPresent()) {
            Attempt attempt = inProgress.get();
            factory.ensureResumePackageMatches(attempt, request);
            attempt.setLastActiveAt(now);
            Attempt saved = attempts.save(attempt);
            log.info("EXAM_ATTEMPT_RESUME studentId={} attemptId={} quizId={} assignmentId={}", persistedStudent, saved.getId(), request.quizId(), request.assignmentId());
            liveChanged(saved);
            effects.evictReads(tenant, saved, assignment, studentId);
            AttemptResponse result = AttemptResponses.resumed(saved,
                    deadlines.effectiveDeadline(saved, assignment), assignment.getMaxDurationMinutes());
            complete(receipt, result, version(saved));
            return result;
        }

        deadlines.ensureOpen(assignment, now);
        // Cached projection: the package_json and the quiz jsonb columns are not loaded per start.
        QuizStartInfo info = packages.startInfo(tenant, request.quizId(), assignedQuiz.quizVersionId());
        factory.validatePackageContract(request, info);
        ensureLimit(assignment, tenant, request.quizId(), persistedStudent);
        Attempt attempt = factory.newAttempt(tenant, persistedStudent, request, assignment, info, now, key);
        if (request.assignmentId() == null) {
            int partSize = practiceQuestionIds(attempt).size();
            if (partSize == 0) throw new BadRequestException("self-practice part does not exist");
            attempt.setTotalQuestions(partSize);
        }
        attempt.setClassId(attemptClass(assignment, learner == null ? null : learner.getAcademicClassId()));
        attempt.setLastActiveAt(now);
        Attempt saved;
        try {
            saved = attempts.saveAndFlush(attempt);
        } catch (DataIntegrityViolationException raced) {
            // uq_lms_attempts_single_in_progress: a concurrent start already opened the attempt.
            throw new ConflictException("an attempt is already in progress for this quiz");
        }
        log.info("EXAM_ATTEMPT_START studentId={} attemptId={} quizId={} assignmentId={} mode={}", persistedStudent, saved.getId(), request.quizId(), request.assignmentId(), saved.getMode());
        liveChanged(saved);
        effects.evictReads(tenant, saved, assignment, studentId); // studentId is the caller's login user id
        AttemptResponse result = AttemptResponses.of(saved);
        complete(receipt, result, version(saved));
        return result;
    }

    /** Keeps answers so far on the open attempt for resume (start returns them); submit merges and grades them. */
    @Transactional("postgresTransactionManager")
    public AttemptResponse saveDraft(String id, AttemptDraftRequest request, UserAccessContext access) {
        Attempt attempt = ownAttempt(id, access);
        editable(attempt);
        if (request == null || request.answers() == null || request.answers().isEmpty()) return AttemptResponses.of(attempt);
        boolean otherPackage = request.packageHash() != null && !Objects.equals(attempt.getPackageHash(), request.packageHash());
        if (otherPackage) throw new BadRequestException("package_hash conflict");
        if (request.answers().size() > MAX_DRAFT_ANSWERS) throw new BadRequestException("too many answers in draft");
        OffsetDateTime now = now();
        Map<String, AttemptAnswer> answers = new LinkedHashMap<>(map(attempt.getAnswers()));
        boolean changed = false;
        for (Map.Entry<String, Object> sent : request.answers().entrySet()) {
            String questionId = sent.getKey();
            Object value = sent.getValue();
            if (questionId == null || questionId.isBlank() || questionId.matches(".*[.$].*")) throw new BadRequestException("invalid question id");
            AttemptAnswer kept = answers.get(questionId);
            if (checked(kept) || (kept == null ? value == null : Objects.equals(kept.getAnswer(), value))) continue;
            changed = true;
            if (value == null) answers.remove(questionId); else answers.put(questionId, answer(questionId, value, Map.of(), now));
        }
        // A draft the server already holds (the question was just checked, or a resend) writes nothing and tells no teacher.
        if (!changed) return AttemptResponses.of(attempt);
        attempt.setAnswers(answers);
        attempt.setLastActiveAt(now);
        Attempt saved = attempts.save(attempt);
        liveChanged(saved);
        return AttemptResponses.of(saved);
    }

    /**
     * Practice: the learner checked this question and saw whether it was right, so the answer is final. It is kept on the
     * open attempt marked {@code checked}; drafts and the hand-in no longer change it, also from another browser (#547).
     * A test never shows a result early, so there the call is only acknowledged.
     */
    public AnswerResultResponse saveAnswer(String id, String questionId, SaveAnswerRequest request, UserAccessContext access) {
        if (submitTx == null) return saveAnswerOnce(id, questionId, request, access);
        try {
            return submitTx.execute(status -> saveAnswerOnce(id, questionId, request, access));
        } catch (ObjectOptimisticLockingFailureException raced) { // the draft autosave runs at the same moment
            return submitTx.execute(status -> saveAnswerOnce(id, questionId, request, access));
        }
    }

    private AnswerResultResponse saveAnswerOnce(String id, String questionId, SaveAnswerRequest request, UserAccessContext access) {
        if (questionId.contains(".") || questionId.contains("$")) throw new BadRequestException("invalid question id");
        Attempt attempt = mutable(id, access, false).attempt();
        editable(attempt);
        if (!Assignment.KIND_TRAINING.equals(attempt.getMode()) || request == null || request.answer() == null
                || !policy.isOwner(attempt, access)) {
            return new AnswerResultResponse(id, questionId, false);
        }
        Map<String, AttemptAnswer> answers = new LinkedHashMap<>(map(attempt.getAnswers()));
        if (!checked(answers.get(questionId))) {
            if (answers.size() >= MAX_DRAFT_ANSWERS && !answers.containsKey(questionId)) throw new BadRequestException("too many answers in draft");
            OffsetDateTime now = now();
            answers.put(questionId, answer(questionId, request.answer(), CHECKED, now));
            attempt.setAnswers(answers);
            attempt.setLastActiveAt(now);
            liveChanged(attempts.save(attempt));
        }
        return new AnswerResultResponse(id, questionId, true);
    }

    private static final Map<String, Object> CHECKED = Map.of("checked", true);

    private static boolean checked(AttemptAnswer answer) {
        return answer != null && answer.getClientResult() != null && Boolean.TRUE.equals(answer.getClientResult().get("checked"));
    }

    /** Legacy compatibility endpoint. Offline state remains client-side until final submit. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public AttemptSyncResponse sync(String id, AttemptSyncRequest request, UserAccessContext access) {
        Attempt attempt = mutable(id, access, false).attempt();
        AttemptResponse view = AttemptResponses.of(attempt);
        // Only a handed-in attempt has a score to hide; the assignment is not loaded for the common in-progress sync.
        if (LmsStatePolicy.attemptIsCompleted(attempt.getStatus())) {
            view = AttemptResponses.held(view, heldUntil(assignmentOf(tenant(access.tenantId()), attempt)));
        }
        if (request != null && !Objects.equals(attempt.getPackageHash(), request.packageHash())) {
            return new AttemptSyncResponse("conflict", view, List.of("package_hash"));
        }
        return new AttemptSyncResponse(attempt.getStatus(), view, List.of());
    }

    /** Autosave can win the {@code @Version} race with the hand-in: retry once in a fresh transaction. */
    public AttemptSubmitResponse submit(String id, SubmitAttemptRequest request, UserAccessContext access) {
        if (submitTx == null) return submitOnce(id, request, access);
        try {
            return submitTx.execute(status -> submitOnce(id, request, access));
        } catch (ObjectOptimisticLockingFailureException raced) {
            return submitTx.execute(status -> submitOnce(id, request, access));
        }
    }

    private AttemptSubmitResponse submitOnce(String id, SubmitAttemptRequest request, UserAccessContext access) {
        Timer.Sample sample = meterRegistry == null ? null : Timer.start(meterRegistry);
        String tenant = tenant(access.tenantId());
        Owned owned = mutable(id, access, true); // submit always reads the assignment fresh: deadlines decide late/closed
        Attempt attempt = owned.attempt();
        OffsetDateTime hold = heldUntil(owned.assignment());
        if (request != null && request.packageHash() != null && !Objects.equals(attempt.getPackageHash(), request.packageHash())) throw new BadRequestException("package_hash conflict");
        String submitKey = blank(request == null ? null : request.idempotencyKey());
        LmsSyncOperationService.Receipt receipt = reserve(tenant, access.userId(), submitKey,
                "quiz.attempt.submit", id, request, version(attempt));
        if (receipt != null && receipt.replayed()) return AttemptResponses.held(sync.result(receipt, AttemptSubmitResponse.class), hold);
        if (submitKey != null && submitKey.equals(blank(attempt.getSubmitIdempotencyKey()))) {
            complete(receipt, AttemptResponses.submit(attempt), version(attempt));
            return AttemptResponses.held(AttemptResponses.submit(attempt), hold);
        }
        if (!LmsStatePolicy.attemptIsEditable(attempt.getStatus()) && !closedBeforeAnyAnswer(attempt, request)) {
            AttemptSubmitResponse result = AttemptResponses.submit(attempt);
            complete(receipt, result, version(attempt));
            return AttemptResponses.held(result, hold);
        }
        if (submitKey != null && blank(attempt.getSubmitIdempotencyKey()) != null) {
            throw new ConflictException("attempt submission is already in progress");
        }
        Map<String, AttemptAnswer> answers = new LinkedHashMap<>(map(attempt.getAnswers()));
        if (request != null && request.answers() != null) request.answers().forEach((qid, answer) -> { if (!checked(answers.get(qid))) answers.put(qid, answer(qid, answer, Map.of(), now())); });
        // submittedAt is accepted for wire compatibility only; expiry and audit authority are server time.
        OffsetDateTime submitted = now();
        // Past deadline + grace the payload answers are still graded and stored as a late hand-in, never dropped.
        boolean late = deadlines.isLate(attempt, owned.assignment(), submitted);
        if (submitKey != null) attempt.setSubmitIdempotencyKey(submitKey);
        Score score = finish(attempt, answers, tenant, submitted, late);
        Attempt saved = attempts.save(attempt);
        log.info("EXAM_ATTEMPT_SUBMIT studentId={} attemptId={} quizId={} assignmentId={} score={}/{} percent={}% passed={} late={}", saved.getStudentId(), saved.getId(), saved.getQuizId(), saved.getAssignmentId(), score.score(), score.max(), score.percent(), score.passed(), late);
        effects.submitted(saved, owned.assignment(), tenant, score, submitted, late, access.userId());
        if (homeActivity != null) homeActivity.handedIn(saved);
        if (live != null && request != null) live.integrityReported(saved, request.clientEvents());
        liveChanged(saved);
        if (request != null) events.recordClientBatch(saved.getTenantId(), saved.getId(), saved.getQuizId(), saved.getPackageId(), request.clientEvents());
        if (sample != null) sample.stop(meterRegistry.timer("erg.lms.attempt.submit", "result", score.passed() ? "passed" : "failed"));
        AttemptSubmitResponse result = new AttemptSubmitResponse(score.score(), score.max(), score.percent(), score.passed());
        complete(receipt, result, version(saved));
        return AttemptResponses.held(result, hold);
    }

    /** Offline import: builds, server-grades and stores the finished attempt (server clock is authoritative). */
    Attempt saveImported(String tenant, Student student, QuizPackage pkg, Assignment assignment, String key,
            Map<String, Object> clientMeta, Map<String, Object> answers) {
        OffsetDateTime now = now();
        Attempt attempt = factory.newAttempt(tenant, student.getId(), new StartAttemptRequest(assignment.getId(), pkg.getQuizId(),
                pkg.getId(), pkg.getContentHash()), assignment,
                QuizStartInfo.of(quizzes.findByTenantIdAndId(tenant, pkg.getQuizId()).orElse(null), pkg), now, key);
        attempt.setClassId(attemptClass(assignment, student.getAcademicClassId()));
        attempt.setSubmitIdempotencyKey(key); attempt.setClient(clientMeta);
        Map<String, AttemptAnswer> stored = new LinkedHashMap<>(); answers.forEach((qid, value) -> stored.put(qid, answer(qid, value, Map.of(), now)));
        boolean late = deadlines.effectiveDeadline(attempt, assignment) instanceof OffsetDateTime deadline && now.isAfter(deadline);
        Score score = finish(attempt, stored, tenant, now, late); Attempt saved = attempts.saveAndFlush(attempt);
        effects.submitted(saved, assignment, tenant, score, now, late);
        if (homeActivity != null) homeActivity.handedIn(saved);
        return saved;
    }

    /**
     * Teacher grade for one answer awaiting manual review. Recomputes totals from the normalized answer rows and
     * moves the attempt to {@code graded} once no manual answer is left; the attempt {@code @Version} plus the
     * optional {@code expectedVersion} reject concurrent graders with 409.
     */
    @Transactional("postgresTransactionManager")
    public AttemptResponse gradeManualAnswer(String attemptId, String questionId, ManualGradeRequest request,
            UserAccessContext access) {
        String tenant = tenant(access.tenantId());
        Attempt attempt = attempts.findByTenantIdAndId(tenant, attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("attempt not found"));
        Assignment assignment = assignmentOf(tenant, attempt);
        if (!policy.isReviewer()) throw new ForbiddenException("Grading requires a teacher grading permission");
        policy.ensureReviewScope(assignment, attempt.getStudentId(), access);
        if (request == null || request.points() == null) throw new BadRequestException("points is required");
        if (request.expectedVersion() != null && request.expectedVersion() != version(attempt)) {
            throw new ConflictException("Attempt has been updated by another request.");
        }
        if (!LmsStatePolicy.attemptNeedsReview(attempt.getStatus())) throw new ConflictException("attempt is not awaiting manual grading");
        if (blank(attempt.getQuizVersionId()) == null) throw new BadRequestException("attempt has no published version to grade");
        var result = grading.gradeManualAnswer(tenant, attempt.getId(), attempt.getQuizVersionId(), questionId,
                BigDecimal.valueOf(request.points()), access.userId());
        attempt.setScore(result.score().doubleValue());
        attempt.setMaxScore(result.maxScore().doubleValue());
        attempt.setPercent(result.percent());
        attempt.setPassed(result.passed());
        attempt.setStatus(result.needsManualGrade() ? LmsStatePolicy.manualReviewAttemptState() : LmsStatePolicy.gradedAttemptState());
        attempt.setUpdatedAt(now());
        Attempt saved = attempts.save(attempt);
        log.info("EXAM_ATTEMPT_GRADED attemptId={} questionId={} graderId={} status={}", saved.getId(), questionId, access.userId(), saved.getStatus());
        events.record(null, saved.getTenantId(), saved.getId(), saved.getQuizId(), saved.getPackageId(), "attempt_answer_graded", questionId, null, Map.of("score", result.score().doubleValue(), "status", saved.getStatus()), now());
        // An older attempt must not overwrite student_progress written by the learner's newer hand-in.
        boolean latest = attempts.findLatestSubmitted(tenant, saved.getAssignmentId(), saved.getStudentId())
                .map(newest -> newest.getId().equals(saved.getId())).orElse(true);
        if (latest) progress.project(saved, assignment, tenant);
        if (LmsStatePolicy.gradedAttemptState().equals(saved.getStatus())) {
            effects.graded(saved, tenant);
            if (homeActivity != null) homeActivity.graded(saved);
        }
        effects.evictReads(tenant, saved, assignment);
        return AttemptResponses.of(saved);
    }

    private record Owned(Attempt attempt, Assignment assignment) { }

    /** A "Kiểm tra" score stays hidden from the learner until the class test window ends (BUG-098); reviewers see it. */
    private OffsetDateTime heldUntil(Assignment assignment) {
        return policy.isReviewer() ? null : LmsResultRelease.heldUntil(LmsResultRelease.releaseAt(assignment), now());
    }
    record Score(double score, double max, double percent, boolean passed) { }

    /**
     * The caller's own attempt, or a reviewer's. The assignment is loaded only when the caller needs it (submit deadlines,
     * the reviewer scope): autosave and sync never use it, so the owner path skips that query.
     */
    /** Draft autosave belongs to the learner: a reviewer who may read or grade the attempt must not overwrite its answers. */
    private Attempt ownAttempt(String id, UserAccessContext access) {
        Attempt attempt = attempts.findByTenantIdAndId(tenant(access.tenantId()), id).orElseThrow(() -> new ResourceNotFoundException("attempt not found"));
        if (!policy.isOwner(attempt, access)) throw new ForbiddenException("You can only save answers on your own attempt");
        return attempt;
    }

    private Owned mutable(String id, UserAccessContext access, boolean withAssignment) {
        Attempt attempt = attempts.findByTenantIdAndId(tenant(access.tenantId()), id).orElseThrow(() -> new ResourceNotFoundException("attempt not found"));
        if (!withAssignment && policy.isOwner(attempt, access)) return new Owned(attempt, null);
        Assignment assignment = assignmentOf(tenant(access.tenantId()), attempt);
        policy.ensureAttemptAccess(attempt, assignment, access);
        return new Owned(attempt, assignment);
    }

    /**
     * Grades and closes the attempt. Answers are filtered to the version's (or legacy quiz's) real question ids.
     * Without a gradable published version the attempt is never auto-scored: it waits for review with score 0.
     */
    private Score finish(Attempt attempt, Map<String, AttemptAnswer> submittedAnswers, String tenant,
            OffsetDateTime submitted, boolean late) {
        Set<String> questionIds = attempt.getAssignmentId() == null ? practiceQuestionIds(attempt)
                : grading.runtimeQuestionIds(attempt.getQuizVersionId());
        boolean versioned = !questionIds.isEmpty();
        if (!versioned) {
            questionIds = new LinkedHashSet<>(quizzes.findByTenantIdAndId(tenant, attempt.getQuizId())
                    .map(Quiz::getQuestionIds).map(this::list).orElse(List.of()));
        }
        Map<String, AttemptAnswer> answers = new LinkedHashMap<>();
        Set<String> allowed = questionIds;
        submittedAnswers.forEach((qid, value) -> { if (allowed.contains(qid)) answers.put(qid, value); });
        long nonEmpty = submittedAnswers.values().stream().filter(v -> v != null && v.getAnswer() != null).count();
        long kept = answers.values().stream().filter(v -> v != null && v.getAnswer() != null).count();
        if (kept < nonEmpty) {
            log.warn("EXAM_ATTEMPT_ANSWERS_DROPPED attemptId={} quizId={} versionId={} submitted={} kept={} dropped={}",
                    attempt.getId(), attempt.getQuizId(), attempt.getQuizVersionId(), nonEmpty, kept, nonEmpty - kept);
        }
        // BUG-101: every answer keyed to unknown question ids means a package/version mismatch, not a 0 score.
        boolean allDropped = versioned && nonEmpty > 0 && kept == 0;
        attempt.setAnswers(allDropped ? new LinkedHashMap<>(submittedAnswers) : answers);
        attempt.setSubmittedAt(submitted); attempt.setUpdatedAt(now());
        attempt.setLastActiveAt(attempt.getUpdatedAt()); attempt.setLate(late);
        Optional<QuizAttemptGradingService.GradedAttempt> graded = versioned && !allDropped
                ? grading.gradeSubmission(tenant, attempt.getId(), attempt.getQuizVersionId(), raw(answers), questionIds)
                : Optional.empty();
        Score score;
        if (graded.isPresent()) {
            var result = graded.get();
            score = new Score(result.score().doubleValue(), result.maxScore().doubleValue(), result.percent(), result.passed());
            attempt.setStatus(result.needsManualGrade() ? LmsStatePolicy.manualReviewAttemptState() : LmsStatePolicy.submittedAttemptState());
            attempt.setTotalQuestions(result.totalQuestions());
        } else {
            log.warn("EXAM_ATTEMPT_UNGRADED attemptId={} quizId={} reason={}", attempt.getId(), attempt.getQuizId(),
                    allDropped ? "all_answers_dropped" : "no_published_version");
            score = new Score(0, Math.max(0, questionIds.size()), 0, false);
            attempt.setStatus(LmsStatePolicy.manualReviewAttemptState());
            attempt.setTotalQuestions(questionIds.size());
        }
        attempt.setScore(score.score()); attempt.setMaxScore(score.max()); attempt.setPercent(score.percent());
        attempt.setPassed(score.passed()); attempt.setSubmittedCount(allDropped ? submittedAnswers.size() : answers.size());
        return score;
    }

    /** Sweep entry (P2-5): closes the attempt when its deadline plus grace passed; true when it was closed. */
    @Transactional("postgresTransactionManager")
    public boolean closeIfExpired(String tenant, String attemptId, OffsetDateTime now) {
        Attempt attempt = attempts.findByTenantIdAndId(tenant, attemptId).orElse(null);
        if (attempt == null || !LmsStatePolicy.initialAttemptState().equals(LmsStatePolicy.normalizeState(attempt.getStatus()))) {
            return false;
        }
        Assignment assignment = assignmentOf(tenant, attempt);
        if (!deadlines.isExpired(attempt, assignment, now)) return false;
        autoClose(attempt, assignment, tenant, now);
        effects.evictReads(tenant, attempt, assignment);
        return true;
    }

    /** Closes an in-progress attempt whose deadline plus grace passed, grading whatever the server holds. */
    private Attempt autoClose(Attempt attempt, Assignment assignment, String tenant, OffsetDateTime now) {
        boolean late = !deadlines.cutShort(attempt, assignment);
        Score score = finish(attempt, new LinkedHashMap<>(map(attempt.getAnswers())), tenant, now, late);
        Attempt saved = attempts.save(attempt);
        log.info("EXAM_ATTEMPT_AUTO_CLOSED attemptId={} studentId={} score={}", saved.getId(), saved.getStudentId(), score.score());
        events.record(null, saved.getTenantId(), saved.getId(), saved.getQuizId(), saved.getPackageId(), "attempt_auto_closed", null, null, Map.of("score", score.score(), "late", late), now);
        progress.project(saved, assignment, tenant);
        if (homeActivity != null) homeActivity.handedIn(saved);
        liveChanged(saved);
        return saved;
    }

    /** A self-practice attempt has no assignment row: it behaves like an open training assignment of the learner's class. */
    private Assignment assignmentOf(String tenant, Attempt attempt) {
        return attempt.getAssignmentId() == null ? practiceAssignment(tenant, attempt.getQuizId(), attempt.getClassId())
                : policy.assignment(tenant, attempt.getAssignmentId());
    }

    /** The questions of the attempt's self-practice part, in version order; a pre-BUG-035 attempt (no part) has all of them. */
    private Set<String> practiceQuestionIds(Attempt attempt) {
        Set<String> all = grading.runtimeQuestionIds(attempt.getQuizVersionId());
        int part = practicePart(attempt);
        if (part == 0) return all;
        return new LinkedHashSet<>(SelfPracticeParts.slice(List.copyOf(all), part, grading.roomyParts(attempt.getQuizVersionId())));
    }

    private static int practicePart(Attempt attempt) {
        Object part = map(attempt.getPolicySnapshot()).get("part");
        return part instanceof Number number ? number.intValue() : 0;
    }

    private static Assignment practiceAssignment(String tenant, String quizId, String classId) {
        Assignment practice = new Assignment();
        practice.setTenantId(tenant);
        practice.setQuizId(quizId);
        practice.setKind(Assignment.KIND_TRAINING);
        practice.setAcademicClassId(classId);
        practice.setStatus("active");
        return practice;
    }

    private void ensureLimit(Assignment a, String tenant, String quiz, String student) { if (a.getId() != null && attempts.limitReached(tenant, a.getId(), quiz, student, a.effectiveAttemptLimit())) throw new ConflictException("attempt limit reached"); }
    private void editable(Attempt a) { if (!LmsStatePolicy.attemptIsEditable(a.getStatus())) throw new BadRequestException("attempt already submitted"); }
    private Map<String,Object> raw(Map<String,AttemptAnswer> answers) { Map<String,Object> out = new LinkedHashMap<>(); answers.forEach((k,v) -> out.put(k, v == null ? null : v.getAnswer())); return out; }
    private AttemptAnswer answer(String id, Object value, Map<String,Object> client, OffsetDateTime at) { return new AttemptAnswer(id, value, client, at); }
    private LmsSyncOperationService.Receipt reserve(String tenant, String account, String key, String type,
                                                     String entityId, Object payload, Long expectedVersion) {
        if (sync == null || key == null || key.isBlank()) return null;
        return sync.reserve(tenant, account, key, key, type, entityId, payload, expectedVersion).orElse(null);
    }
    private void complete(LmsSyncOperationService.Receipt receipt, Object result, long version) {
        if (receipt != null) sync.complete(receipt, result, version);
    }
    private long version(Attempt attempt) { return attempt.getRecordVersion() == null ? 0L : attempt.getRecordVersion(); }
    private String tenant(String value) { return AuthenticatedTenant.require(value); }
    private OffsetDateTime now() { return OffsetDateTime.now(clock); }
    private String blank(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    /** BUG-101: the server closed the attempt (deadline sweep) holding no answer and the learner never handed in; their hand-in is graded, as late, instead of the stored 0. */
    private boolean closedBeforeAnyAnswer(Attempt attempt, SubmitAttemptRequest request) {
        return blank(attempt.getSubmitIdempotencyKey()) == null
                && map(attempt.getAnswers()).values().stream().noneMatch(a -> a != null && a.getAnswer() != null)
                && request != null && request.answers() != null
                && request.answers().values().stream().anyMatch(Objects::nonNull);
    }
    /**
     * The class an attempt counts for: the assignment's class for class homework; the learner's own class for class-less,
     * group and students homework, whose recipients can sit in other classes than the first one (BUG-033).
     */
    static String attemptClass(Assignment assignment, String learnerClassId) {
        String assignmentClass = assignment.getAcademicClassId() == null || assignment.getAcademicClassId().isBlank() ? null : assignment.getAcademicClassId();
        String mode = assignment.getRecipientMode() == null ? "class" : assignment.getRecipientMode().trim();
        boolean ownClass = assignmentClass == null || (!"class".equalsIgnoreCase(mode) && learnerClassId != null && !learnerClassId.isBlank());
        return ownClass ? learnerClassId : assignmentClass;
    }
    private <T> List<T> list(List<T> value) { return value == null ? List.of() : value; }
    private static <K,V> Map<K,V> map(Map<K,V> value) { return value == null ? Map.of() : value; }
}
