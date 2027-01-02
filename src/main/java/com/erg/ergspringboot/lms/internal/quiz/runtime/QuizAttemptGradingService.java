package com.erg.ergspringboot.lms.internal.quiz.runtime;

import com.erg.ergspringboot.lcms.persistence.quiz.runtime.AttemptAnswerRow;
import com.erg.ergspringboot.lcms.persistence.quiz.runtime.StudentProgress;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestion;
import com.erg.ergspringboot.lcms.persistence.quiz.runtime.AttemptAnswerRowRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.runtime.StudentProgressRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestionRepository;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionRepository;
import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.platform.security.TenantContext;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Savepoint;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.ConnectionCallback;
import com.erg.ergspringboot.lms.SelfPracticeParts;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Server-authoritative grading of a submitted attempt against its pinned quiz version (spec §6).
 *
 * <p>Grades every auto-gradable question with {@link GradingEngine}, upserts a normalized
 * {@code attempt_answers} row per question (only overwriting when this grade is newer), sums awarded
 * points, and returns the recomputed score. Manual (essay) questions are recorded as needing review and
 * excluded from the auto total. Callers persist the score onto the attempt; this service owns the
 * per-question rows so reports read from a normalized source.
 */
@Service
@Transactional(value = "postgresTransactionManager")
public class QuizAttemptGradingService {

    public record GradedAttempt(
            BigDecimal score,
            BigDecimal maxScore,
            double percent,
            boolean passed,
            boolean needsManualGrade,
            int gradedCount,
            int totalQuestions
    ) {
    }

    private static final int SCALE = 2;
    private static final double DEFAULT_PASS_PERCENT = 50.0;
    private static final Logger log = LoggerFactory.getLogger(QuizAttemptGradingService.class);
    // assignment_id is nullable and the unique index treats nulls as distinct: update-then-insert, not ON CONFLICT.
    private static final String PROGRESS_UPDATE = """
            update student_progress set student_name = ?, quiz_title = ?, class_id = ?, mode = ?, status = ?,
                answered_count = ?, total_questions = ?, percent_complete = ?, score = ?, passed = ?,
                started_at = coalesce(started_at, ?), submitted_at = ?, last_active_at = ?, updated_at = ?
            where tenant_id = ? and student_user_id = ? and quiz_id = ? and assignment_id is not distinct from ?
            """;
    private static final String PROGRESS_INSERT = """
            insert into student_progress (student_name, quiz_title, class_id, mode, status, answered_count,
                total_questions, percent_complete, score, passed, started_at, submitted_at, last_active_at, updated_at,
                tenant_id, student_user_id, quiz_id, assignment_id, id, created_at)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final QuizVersionRepository quizVersionRepository;
    private final QuizVersionQuestionRepository questionRepository;
    private final AttemptAnswerRowRepository answerRowRepository;
    private final StudentProgressRepository studentProgressRepository;
    private final GradingEngine gradingEngine;
    private JdbcTemplate jdbc; // null only in hand-built instances (unit tests), which keep the repository path
    /**
     * A published version never changes (a republish makes a new version id), so every submit of one exam reuses its
     * questions and pass mark instead of reloading the question bodies and the whole version. Keyed by the caller's
     * tenant so a version is only ever served to the tenant that could read it; bounded, entries are read-only.
     */
    private final Cache<String, PublishedVersion> publishedVersions = Caffeine.newBuilder().maximumSize(256).build();

    private record PublishedVersion(List<QuizVersionQuestion> questions, double passPercent) {
    }

    public QuizAttemptGradingService(
            QuizVersionRepository quizVersionRepository,
            QuizVersionQuestionRepository questionRepository,
            AttemptAnswerRowRepository answerRowRepository,
            StudentProgressRepository studentProgressRepository,
            GradingEngine gradingEngine
    ) {
        this.quizVersionRepository = quizVersionRepository;
        this.questionRepository = questionRepository;
        this.answerRowRepository = answerRowRepository;
        this.studentProgressRepository = studentProgressRepository;
        this.gradingEngine = gradingEngine;
    }

    @Autowired
    void setJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Grades a submitted attempt. {@code answersByQuestionId} maps runtime question id -> raw answer.
     * Returns the recomputed score; when the pinned version is unavailable the caller keeps its own
     * fallback scoring.
     */
    public Optional<GradedAttempt> gradeSubmission(
            String tenantId,
            String attemptId,
            String quizVersionId,
            Map<String, Object> answersByQuestionId
    ) {
        return gradeSubmission(tenantId, attemptId, quizVersionId, answersByQuestionId, null);
    }

    /** As above, scoring only {@code onlyRuntimeIds} (a self-practice part); null grades the whole version. */
    public Optional<GradedAttempt> gradeSubmission(
            String tenantId,
            String attemptId,
            String quizVersionId,
            Map<String, Object> answersByQuestionId,
            java.util.Set<String> onlyRuntimeIds
    ) {
        if (quizVersionId == null || quizVersionId.isBlank()) {
            return Optional.empty();
        }
        List<QuizVersionQuestion> questions = published(quizVersionId).questions();
        if (onlyRuntimeIds != null) {
            questions = questions.stream().filter(question -> onlyRuntimeIds.contains(question.getRuntimeQuestionId())).toList();
        }
        if (questions.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> answers = answersByQuestionId == null ? Map.of() : answersByQuestionId;

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        BigDecimal awardedTotal = BigDecimal.ZERO;
        BigDecimal maxTotal = BigDecimal.ZERO;
        boolean anyManual = false;
        int gradedCount = 0;
        Map<String, AttemptAnswerRow> existingRows = new HashMap<>();
        List<String> questionIds = questions.stream().map(QuizVersionQuestion::getId).toList();
        answerRowRepository.findByAttemptIdAndQuizVersionQuestionIdIn(attemptId, questionIds)
                .forEach(row -> existingRows.put(row.getQuizVersionQuestionId(), row));
        List<AttemptAnswerRow> changedRows = new ArrayList<>(questions.size());

        for (QuizVersionQuestion question : questions) {
            BigDecimal maxPoints = question.getPoints() == null ? BigDecimal.ZERO : question.getPoints();
            // Survey (likert) questions score 0 and don't inflate the denominator (spec §6).
            if (!"survey".equals(question.getGradingPolicy())) {
                maxTotal = maxTotal.add(maxPoints);
            }
            Object rawAnswer = answers.get(question.getRuntimeQuestionId());

            if ("manual".equals(question.getGradingPolicy())) {
                anyManual = true;
                upsertAnswerRow(tenantId, attemptId, question, rawAnswer,
                        new GradeResult(null, false, BigDecimal.ZERO, true), "server", now,
                        existingRows, changedRows);
                continue;
            }
            if ("survey".equals(question.getGradingPolicy())) {
                upsertAnswerRow(tenantId, attemptId, question, rawAnswer,
                        new GradeResult(null, false, BigDecimal.ZERO, false), "server", now,
                        existingRows, changedRows);
                continue;
            }

            GradeResult result = gradingEngine.grade(
                    question.getKind(), rawAnswer, question.getAnswerKey(), maxPoints);
            awardedTotal = awardedTotal.add(result.awardedPoints());
            gradedCount++;
            upsertAnswerRow(tenantId, attemptId, question, rawAnswer, result, "server", now,
                    existingRows, changedRows);
        }
        if (!changedRows.isEmpty()) {
            answerRowRepository.saveAll(changedRows);
        }

        return Optional.of(totals(quizVersionId, awardedTotal, maxTotal, anyManual, gradedCount, questions.size()));
    }

    /** quiz_version_questions.id -> runtime question id of a published (immutable) version, from the published-version cache. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Map<String, String> runtimeIdsByVersionQuestionId(String quizVersionId) {
        if (quizVersionId == null || quizVersionId.isBlank()) return Map.of();
        Map<String, String> ids = new java.util.LinkedHashMap<>();
        published(quizVersionId).questions().forEach(question -> ids.put(question.getId(), question.getRuntimeQuestionId()));
        return ids;
    }

    /** Questions of a published version in version order, answer keys included: teacher callers, and a learner's review once the test window is over. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public List<QuizVersionQuestion> versionQuestions(String quizVersionId) {
        if (quizVersionId == null || quizVersionId.isBlank()) return List.of();
        return published(quizVersionId).questions();
    }

    /** Runtime question ids of a published version; submitted answers are filtered to this set. */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    /** Whether the quiz of this version has the larger "Tự ôn" parts of a new topic ({@link SelfPracticeParts}). */
    public boolean roomyParts(String quizVersionId) {
        return jdbc != null && jdbc.queryForList("""
                select %s from quiz_versions v
                join lms_quizzes q on q.tenant_id = v.tenant_id and q.id = v.quiz_id
                left join curriculum_topics t on t.tenant_id = q.tenant_id and t.id = q.category_id
                where v.id = ?
                """.formatted(SelfPracticeParts.ROOMY_SQL), Boolean.class, quizVersionId).contains(true);
    }

    public java.util.Set<String> runtimeQuestionIds(String quizVersionId) {
        if (quizVersionId == null || quizVersionId.isBlank()) return java.util.Set.of();
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        published(quizVersionId).questions().forEach(question -> ids.add(question.getRuntimeQuestionId()));
        return ids;
    }

    /**
     * Correct/wrong so far for the teacher's live view; {@code total} counts every question of the version.
     * {@code marks} has one character per question in version order: {@code c} correct, {@code w} wrong (or partly
     * right), {@code p} answered but not auto-graded (manual/survey), {@code -} unanswered.
     */
    public record LiveTally(int correct, int wrong, int total, String marks) {
    }

    /**
     * Grades the answers held so far in memory for the teacher's live view: nothing is written, the version comes
     * from the published-version cache. Manual and survey answers count in neither tally; a partial answer is wrong.
     * Empty when the attempt has no published version. Never throws: it runs inside the student's draft/submit
     * transaction, and an exception crossing this proxy would mark that transaction rollback-only.
     */
    @Transactional(value = "postgresTransactionManager", readOnly = true)
    public Optional<LiveTally> liveTally(String quizVersionId, Map<String, Object> answersByQuestionId) {
        try {
            return tally(quizVersionId, answersByQuestionId);
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
    }

    private Optional<LiveTally> tally(String quizVersionId, Map<String, Object> answersByQuestionId) {
        if (quizVersionId == null || quizVersionId.isBlank()) return Optional.empty();
        List<QuizVersionQuestion> questions = published(quizVersionId).questions();
        if (questions.isEmpty()) return Optional.empty();
        Map<String, Object> answers = answersByQuestionId == null ? Map.of() : answersByQuestionId;
        int correct = 0;
        int wrong = 0;
        StringBuilder marks = new StringBuilder(questions.size());
        for (QuizVersionQuestion question : questions) {
            Object rawAnswer = answers.get(question.getRuntimeQuestionId());
            String policy = question.getGradingPolicy();
            if (rawAnswer == null) {
                marks.append('-');
                continue;
            }
            if ("manual".equals(policy) || "survey".equals(policy)) {
                marks.append('p');
                continue;
            }
            BigDecimal maxPoints = question.getPoints() == null ? BigDecimal.ZERO : question.getPoints();
            GradeResult result = gradingEngine.grade(question.getKind(), rawAnswer, question.getAnswerKey(), maxPoints);
            if (Boolean.TRUE.equals(result.correct()) && !result.partiallyRight()) {
                correct++;
                marks.append('c');
            } else {
                wrong++;
                marks.append('w');
            }
        }
        return Optional.of(new LiveTally(correct, wrong, questions.size(), marks.toString()));
    }

    /**
     * Teacher grade for one manual (essay) answer. Updates the normalized row and recomputes the attempt
     * totals from all rows; {@code needsManualGrade} stays true while another manual answer is ungraded.
     */
    public GradedAttempt gradeManualAnswer(
            String tenantId,
            String attemptId,
            String quizVersionId,
            String runtimeQuestionId,
            BigDecimal points,
            String graderUserId
    ) {
        List<QuizVersionQuestion> questions = published(quizVersionId).questions();
        QuizVersionQuestion target = questions.stream()
                .filter(question -> runtimeQuestionId.equals(question.getRuntimeQuestionId()))
                .findFirst()
                .orElseThrow(() -> new com.erg.ergspringboot.exception.ResourceNotFoundException("question not found in attempt"));
        BigDecimal maxPoints = target.getPoints() == null ? BigDecimal.ZERO : target.getPoints();
        if (points == null || points.signum() < 0 || points.compareTo(maxPoints) > 0) {
            throw new com.erg.ergspringboot.exception.BadRequestException("points must be between 0 and " + maxPoints.toPlainString());
        }
        Map<String, AttemptAnswerRow> rows = new HashMap<>();
        answerRowRepository.findByAttemptIdAndQuizVersionQuestionIdIn(attemptId,
                        questions.stream().map(QuizVersionQuestion::getId).toList())
                .forEach(row -> rows.put(row.getQuizVersionQuestionId(), row));
        AttemptAnswerRow row = rows.get(target.getId());
        if (row == null || !Boolean.TRUE.equals(row.getNeedsManualGrade())) {
            throw new com.erg.ergspringboot.exception.ConflictException("answer does not need manual grading");
        }
        row.setAwardedPoints(points.setScale(SCALE, RoundingMode.HALF_UP));
        row.setCorrect(points.compareTo(maxPoints) == 0);
        row.setPartiallyRight(points.signum() > 0 && points.compareTo(maxPoints) < 0);
        row.setNeedsManualGrade(false);
        row.setGradedBy(graderUserId);
        row.setGradedAt(OffsetDateTime.now(ZoneOffset.UTC));
        answerRowRepository.save(row);

        BigDecimal awarded = BigDecimal.ZERO;
        BigDecimal max = BigDecimal.ZERO;
        boolean pending = false;
        int graded = 0;
        for (QuizVersionQuestion question : questions) {
            if ("survey".equals(question.getGradingPolicy())) continue;
            max = max.add(question.getPoints() == null ? BigDecimal.ZERO : question.getPoints());
            AttemptAnswerRow current = rows.get(question.getId());
            if (current == null) continue;
            if (Boolean.TRUE.equals(current.getNeedsManualGrade())) {
                pending = true;
                continue;
            }
            awarded = awarded.add(current.getAwardedPoints() == null ? BigDecimal.ZERO : current.getAwardedPoints());
            graded++;
        }
        return totals(quizVersionId, awarded, max, pending, graded, questions.size());
    }

    GradedAttempt totals(String quizVersionId, BigDecimal awardedTotal, BigDecimal maxTotal,
            boolean anyManual, int gradedCount, int totalQuestions) {
        // BigDecimal end to end: 57/100 against a 57 pass mark must pass (a double gives 56.99999999999999).
        BigDecimal scaled = awardedTotal.multiply(BigDecimal.valueOf(100));
        BigDecimal percentExact = maxTotal.signum() > 0 ? scaled.divide(maxTotal, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        double percent = Math.min(100.0, Math.max(0.0, percentExact.doubleValue()));
        // The pass decision uses the rounded percent the learner sees: 56.996 shows 57.0 and must pass a 57% mark.
        boolean reached = maxTotal.signum() > 0 && percentExact.compareTo(BigDecimal.valueOf(passPercent(quizVersionId))) >= 0;
        boolean passed = !anyManual && reached;
        return new GradedAttempt(
                awardedTotal.setScale(SCALE, RoundingMode.HALF_UP),
                maxTotal.setScale(SCALE, RoundingMode.HALF_UP),
                percent,
                passed,
                anyManual,
                gradedCount,
                totalQuestions);
    }

    /** Pass threshold from the pinned version's runtime settings ({@code passPercent}, or the editor's {@code passingRate}); 50% when unset. */
    double passPercent(String quizVersionId) {
        return published(quizVersionId).passPercent();
    }

    private PublishedVersion published(String quizVersionId) {
        TenantContext context = TenantContext.current();
        String key = (context == null ? "" : context.tenantId()) + ":" + quizVersionId;
        return publishedVersions.get(key, ignored -> new PublishedVersion(
                List.copyOf(questionRepository.findByQuizVersionIdOrderByOrderIndexAsc(quizVersionId)),
                loadPassPercent(quizVersionId)));
    }

    private double loadPassPercent(String quizVersionId) {
        return quizVersionRepository.findById(quizVersionId)
                .map(QuizVersion::getRuntimeQuiz)
                .map(QuizAttemptGradingService::configuredPassPercent)
                .orElse(DEFAULT_PASS_PERCENT);
    }

    static Double configuredPassPercent(Map<String, Object> runtimeQuiz) {
        if (runtimeQuiz == null) return null;
        List<Object> holders = new ArrayList<>();
        Object settings = runtimeQuiz.get("settings");
        holders.add(settings);
        if (settings instanceof Map<?, ?> map) holders.add(map.get("runtime"));
        holders.add(runtimeQuiz.get("runtime"));
        holders.add(runtimeQuiz.get("result"));
        for (Object holder : holders) {
            if (!(holder instanceof Map<?, ?> map)) continue;
            // The quiz editor saves the threshold as passingRate; the player reads both names in this order.
            Object value = map.get("passPercent") != null ? map.get("passPercent") : map.get("passingRate");
            if (value instanceof Number number) return Math.max(0.0, Math.min(100.0, number.doubleValue()));
            if (value instanceof String text && !text.isBlank()) {
                try {
                    return Math.max(0.0, Math.min(100.0, Double.parseDouble(text.trim())));
                } catch (NumberFormatException ignored) {
                    // fall through to the next holder / default threshold
                }
            }
        }
        return null;
    }

    private void upsertAnswerRow(
            String tenantId,
            String attemptId,
            QuizVersionQuestion question,
            Object rawAnswer,
            GradeResult result,
            String gradedBy,
            OffsetDateTime gradedAt,
            Map<String, AttemptAnswerRow> existingRows,
            List<AttemptAnswerRow> changedRows
    ) {
        AttemptAnswerRow row = existingRows.getOrDefault(question.getId(), new AttemptAnswerRow());
        // Only overwrite when this grade is at least as new (spec §6 only-if-newer upsert).
        if (row.getGradedAt() != null && gradedAt.isBefore(row.getGradedAt())) {
            return;
        }
        row.setAttemptId(attemptId);
        row.setQuizVersionQuestionId(question.getId());
        row.setTenantId(tenantId);
        row.setQuestionKind(question.getKind());
        row.setRawAnswer(rawAnswer);
        row.setCorrect(result.correct());
        row.setPartiallyRight(result.partiallyRight());
        row.setAwardedPoints(result.awardedPoints());
        // A survey (likert) row carries no points, matching its exclusion from the attempt maximum.
        row.setMaxPoints(question.getPoints() == null || "survey".equals(question.getGradingPolicy())
                ? BigDecimal.ZERO : question.getPoints());
        row.setGradedBy(gradedBy);
        row.setGradedAt(gradedAt);
        row.setNeedsManualGrade(result.needsManualGrade());
        changedRows.add(row);
    }

    /**
     * Upserts the live progress projection for the teacher dashboard (spec §1.7) on the caller's connection, inside a
     * JDBC savepoint: a failure here (constraint, trigger, concurrent insert) is undone and logged, and never rolls
     * back the graded attempt. It must not go through Hibernate: a failed flush dooms the whole transaction.
     */
    @Transactional("postgresTransactionManager")
    public void projectProgress(
            String tenantId,
            String studentUserId,
            String studentName,
            String quizId,
            String quizTitle,
            String assignmentId,
            String classId,
            String mode,
            String status,
            int answeredCount,
            int totalQuestions,
            BigDecimal score,
            Boolean passed,
            OffsetDateTime startedAt,
            OffsetDateTime submittedAt
    ) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (jdbc != null) {
            BigDecimal percent = totalQuestions > 0
                    ? BigDecimal.valueOf(answeredCount * 100.0 / totalQuestions).setScale(SCALE, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            Object[] update = {studentName, quizTitle, classId, mode, status, answeredCount, totalQuestions, percent,
                    score, passed, startedAt == null ? now : startedAt, submittedAt, now, now,
                    tenantId, studentUserId, quizId, assignmentId};
            Object[] insert = java.util.Arrays.copyOf(update, update.length + 2);
            insert[update.length] = com.erg.ergspringboot.utils.IdGenerator.newId();
            insert[update.length + 1] = now;
            upsertProgressOnSavepoint(update, insert, quizId);
            return;
        }
        StudentProgress progress = studentProgressRepository
                .findByTenantIdAndStudentUserIdAndQuizIdAndAssignmentId(tenantId, studentUserId, quizId, assignmentId)
                .orElseGet(StudentProgress::new);
        progress.setTenantId(tenantId);
        progress.setStudentUserId(studentUserId);
        progress.setStudentName(studentName);
        progress.setQuizId(quizId);
        progress.setQuizTitle(quizTitle);
        progress.setAssignmentId(assignmentId);
        progress.setClassId(classId);
        progress.setMode(mode);
        progress.setStatus(status);
        progress.setAnsweredCount(answeredCount);
        progress.setTotalQuestions(totalQuestions);
        progress.setPercentComplete(totalQuestions > 0
                ? BigDecimal.valueOf(answeredCount * 100.0 / totalQuestions).setScale(SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO);
        progress.setScore(score);
        progress.setPassed(passed);
        if (progress.getStartedAt() == null) {
            progress.setStartedAt(startedAt == null ? now : startedAt);
        }
        progress.setSubmittedAt(submittedAt);
        progress.setLastActiveAt(now);
        studentProgressRepository.save(progress);
    }

    private void upsertProgressOnSavepoint(Object[] update, Object[] insert, String quizId) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            Savepoint savepoint = connection.setSavepoint();
            try {
                try {
                    if (jdbc.update(PROGRESS_UPDATE, update) == 0) jdbc.update(PROGRESS_INSERT, insert);
                } catch (DuplicateKeyException raced) {
                    connection.rollback(savepoint); // a concurrent write created the row between our update and insert
                    jdbc.update(PROGRESS_UPDATE, update);
                }
            } catch (RuntimeException failure) {
                connection.rollback(savepoint);
                log.warn("EXAM_PROGRESS_PROJECTION_FAILED quizId={} cause={}", quizId, failure.getClass().getSimpleName());
            }
            return null;
        });
    }
}
