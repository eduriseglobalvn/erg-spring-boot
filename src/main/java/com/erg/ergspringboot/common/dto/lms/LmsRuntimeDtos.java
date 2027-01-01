package com.erg.ergspringboot.common.dto.lms;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class LmsRuntimeDtos {

    private LmsRuntimeDtos() {
    }

    public record ContentScope(String type, String schoolId) {
    }

    public record EducationUnitItem(String id, String name) { }
    public record EducationUnitListResponse(List<EducationUnitItem> items) { }
    public record AccessScopeResponse(String tenantId, String currentEducationUnitId, String currentClassId,
            List<String> managedEducationUnitIds, List<String> managedClassIds) { }
    public record ClassItem(String id, String name, String schoolId, String grade, String academicYear) { }
    public record ClassesBySchoolResponse(String schoolId, List<ClassItem> items, AccessScopeResponse scope) { }

    public record QuestionChoice(String id, String label, boolean correct) {
    }

    public record QuizResponse(
            String id,
            ContentScope scope,
            String title,
            String kind,
            String subjectId,
            String levelId,
            List<String> topicIds,
            List<String> questionIds,
            String status,
            int version,
            String packageHash,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    public record QuizDetailResponse(
            QuizResponse quiz,
            List<Object> slides,
            Map<String, Object> settings,
            Map<String, Object> result,
            Map<String, Object> theme
    ) {
    }

    public record QuizPackageResponse(
            int version,
            String packageHash,
            String contentHash,
            String signature,
            String gradingMode,
            QuizDetailResponse quiz,
            Map<String, Object> answerKey,
            /** The stored package id; starting an attempt must echo it back (packageId) with the hash. */
            String id
    ) {
    }

    public record CreateAssignmentRequest(
            @NotBlank String classId,
            @NotEmpty List<String> quizIds,
            @NotBlank String recipientMode,
            List<String> studentIds,
            OffsetDateTime dueAt,
            String teacherNote
    ) {
    }

    public record AssignmentResponse(
            String id,
            String classId,
            String quizId,
            String subjectId,
            List<String> studentIds,
            OffsetDateTime dueAt,
            String teacherNote,
            String status,
            String recipientMode,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            boolean offlineAllowed,
            /** training or testing (owner rule 02/12/2026). */
            String kind
    ) {
    }

    public record AssignmentBatchResponse(List<String> assignmentIds, int recipientCount) {
    }

    public record AssignmentProgressResponse(int submitted, int inProgress, int notStarted, int needsReview) {
    }

    public record StudentAssignmentListResponse(
            List<AssignmentResponse> items,
            int page,
            int size,
            long totalItems,
            int totalPages,
            boolean hasNext
    ) {
        public StudentAssignmentListResponse(List<AssignmentResponse> items) {
            this(items, 0, items == null ? 0 : items.size(), items == null ? 0 : items.size(), 1, false);
        }
    }

    public record AttemptAnswer(Object answer, Map<String, Object> clientResult, OffsetDateTime answeredAt) {
    }

    /**
     * Immutable server policy captured when an attempt starts.  A client may cache this
     * object for resume, but it must never recalculate a deadline or package lineage from
     * mutable assignment/quiz data.
     */
    public record AttemptPolicySnapshotResponse(
            String assignmentId,
            String quizId,
            String quizVersionId,
            String packageId,
            String packageHash,
            String teacherId,
            Integer questionCount,
            Integer durationMinutes,
            OffsetDateTime deadlineAt,
            Integer attemptLimit,
            String gradingMode,
            String quizVersion,
            boolean offlineAllowed,
            OffsetDateTime startedAt,
            OffsetDateTime serverTimeAtStart, OffsetDateTime serverTime, // serverTime: the clock now, for a resumed countdown
            /** Resume answer only: the assignment's own minutes now, 0 = none; {@code durationMinutes} stays as started. */
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            Integer currentDurationMinutes
    ) {
        /** The same snapshot for a resume: the deadline in force now and the assignment's minutes now (null = none, sent as 0). */
        public AttemptPolicySnapshotResponse resumed(OffsetDateTime deadline, Integer minutesNow) {
            return new AttemptPolicySnapshotResponse(assignmentId, quizId, quizVersionId, packageId, packageHash, teacherId,
                    questionCount, durationMinutes, deadline, attemptLimit, gradingMode, quizVersion, offlineAllowed,
                    startedAt, serverTimeAtStart, serverTime, minutesNow == null ? 0 : minutesNow);
        }

        public static AttemptPolicySnapshotResponse from(Map<String, Object> source) {
            if (source == null || source.isEmpty()) {
                return null;
            }
            return new AttemptPolicySnapshotResponse(
                    string(source, "assignmentId"),
                    string(source, "quizId"),
                    string(source, "quizVersionId"),
                    string(source, "packageId"),
                    string(source, "packageHash"),
                    string(source, "teacherId"),
                    integer(source, "questionCount"),
                    integer(source, "durationMinutes"),
                    offsetDateTime(source, "deadlineAt"),
                    integer(source, "attemptLimit"),
                    string(source, "gradingMode"),
                    string(source, "quizVersion"),
                    Boolean.TRUE.equals(source.get("offlineAllowed")),
                    offsetDateTime(source, "startedAt"),
                    offsetDateTime(source, "serverTimeAtStart"), OffsetDateTime.now(java.time.ZoneOffset.UTC), null
            );
        }

        private static String string(Map<String, Object> source, String key) {
            Object value = source.get(key);
            return value == null ? null : value.toString();
        }

        private static Integer integer(Map<String, Object> source, String key) {
            Object value = source.get(key);
            if (value instanceof Number number) {
                return number.intValue();
            }
            if (value == null || value.toString().isBlank()) {
                return null;
            }
            try {
                return Integer.valueOf(value.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        private static OffsetDateTime offsetDateTime(Map<String, Object> source, String key) {
            Object value = source.get(key);
            if (value instanceof OffsetDateTime dateTime) {
                return dateTime;
            }
            if (value == null || value.toString().isBlank()) {
                return null;
            }
            try {
                return OffsetDateTime.parse(value.toString());
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    public record AttemptResponse(
            String id,
            String assignmentId,
            String quizId,
            String studentId,
            String packageId,
            String packageHash,
            String status,
            Map<String, AttemptAnswer> answers,
            /** Null while a test result is held back from the learner (LmsResultRelease, BUG-098). */
            Double score,
            Double maxScore,
            Double percent,
            Boolean passed,
            OffsetDateTime startedAt,
            OffsetDateTime submittedAt,
            OffsetDateTime updatedAt,
            AttemptPolicySnapshotResponse policySnapshot
    ) {
        /** The same attempt with its score fields null: a test result held back from the learner (BUG-098). */
        public AttemptResponse withoutScore() {
            return new AttemptResponse(id, assignmentId, quizId, studentId, packageId, packageHash, status, answers,
                    null, null, null, null, startedAt, submittedAt, updatedAt, policySnapshot);
        }

        /** Source-compatible constructor for list/read-model callers that have no snapshot column. */
        public AttemptResponse(
                String id,
                String assignmentId,
                String quizId,
                String studentId,
                String packageId,
                String packageHash,
                String status,
                Map<String, AttemptAnswer> answers,
                double score,
                double maxScore,
                double percent,
                boolean passed,
                OffsetDateTime startedAt,
                OffsetDateTime submittedAt,
                OffsetDateTime updatedAt
        ) {
            this(id, assignmentId, quizId, studentId, packageId, packageHash, status, answers,
                    score, maxScore, percent, passed, startedAt, submittedAt, updatedAt, null);
        }
    }

    public record StartAttemptRequest(
            String assignmentId, // blank: self-practice of a system-bank quiz of the learner's class curriculum (BUG-035)
            @NotBlank String quizId,
            @NotBlank String packageId,
            @NotBlank String packageHash,
            Integer part // self-practice only: which "Phần" of the quiz (1-based, SelfPracticeParts); null = part 1
    ) {
        public StartAttemptRequest(String assignmentId, String quizId, String packageId, String packageHash) {
            this(assignmentId, quizId, packageId, packageHash, null);
        }
    }

    public record SaveAnswerRequest(
            Object answer,
            Map<String, Object> clientResult,
            OffsetDateTime answeredAt,
            Long expectedVersion,
            String operationId,
            String idempotencyKey
    ) {
        public SaveAnswerRequest(Object answer, Map<String, Object> clientResult, OffsetDateTime answeredAt) {
            this(answer, clientResult, answeredAt, null, null, null);
        }
        public SaveAnswerRequest withIdempotencyKey(String key) {
            return new SaveAnswerRequest(answer, clientResult, answeredAt, expectedVersion, operationId, key);
        }
    }

    public record AttemptDraftRequest(
            Map<String, Object> answers,
            String packageHash,
            String quizVersion,
            List<Map<String, Object>> events,
            Map<String, Object> client,
            Long expectedVersion,
            String operationId,
            String idempotencyKey
    ) {
        public AttemptDraftRequest(Map<String, Object> answers, String packageHash, String quizVersion,
                                   List<Map<String, Object>> events, Map<String, Object> client) {
            this(answers, packageHash, quizVersion, events, client, null, null, null);
        }
        public AttemptDraftRequest withIdempotencyKey(String key) {
            return new AttemptDraftRequest(answers, packageHash, quizVersion, events, client,
                    expectedVersion, operationId, key);
        }
    }

    public record AnswerResultResponse(String attemptId, String questionId, boolean saved) {
    }

    public record SubmitAttemptRequest(
            Map<String, Object> answers,
            OffsetDateTime submittedAt,
            String packageHash,
            String quizVersion,
            Map<String, Object> clientResult,
            List<Map<String, Object>> clientEvents,
            String idempotencyKey
    ) {
        /** Source-compatible constructor; submittedAt is retained for wire compatibility only. */
        public SubmitAttemptRequest(
                Map<String, Object> answers,
                OffsetDateTime submittedAt,
                String packageHash,
                String quizVersion,
                Map<String, Object> clientResult,
                List<Map<String, Object>> clientEvents
        ) {
            this(answers, submittedAt, packageHash, quizVersion, clientResult, clientEvents, null);
        }

        public SubmitAttemptRequest withIdempotencyKey(String key) {
            return new SubmitAttemptRequest(answers, submittedAt, packageHash, quizVersion, clientResult, clientEvents, key);
        }
    }

    /**
     * Score fields are null and {@code resultsAvailableAt} is set while a "Kiểm tra" result is held back from the
     * learner until the class test window ends (BUG-098); afterwards the scores are filled and it is null.
     */
    public record AttemptSubmitResponse(Double score, Double maxScore, Double percent, Boolean passed,
            OffsetDateTime resultsAvailableAt) {
        public AttemptSubmitResponse(double score, double maxScore, double percent, boolean passed) {
            this(score, maxScore, percent, passed, null);
        }
    }

    /** A learner's own latest handed-in attempt; {@code answers} and {@code results} share the runtime question id keys. */
    public record LatestSubmittedAttemptResponse(
            String attemptId, String assignmentId, String quizId, String quizVersionId, String packageHash,
            String status, Double score, Double maxScore, Double percent, Boolean passed,
            OffsetDateTime startedAt, OffsetDateTime submittedAt,
            Map<String, Object> answers, Map<String, QuestionOutcome> results, boolean attemptsExhausted,
            /** Set while the result is held back (BUG-098): score fields are null and {@code results} is empty until then. */
            OffsetDateTime resultsAvailableAt,
            /** Runtime question id to its key, only for a test whose class window has ended (#280); empty otherwise. */
            Map<String, Object> answerKey
    ) {
    }

    public record QuestionOutcome(boolean correct, boolean partiallyRight, double awardedPoints, double maxPoints,
            boolean needsManualGrade) {
    }

    /** Contents of a {@code .ergresult} file: the exported {@code body} plus its SHA-256 {@code checksum}. */
    public record ImportPortableResultRequest(
            @jakarta.validation.constraints.NotNull Map<String, Object> body,
            @NotBlank String checksum
    ) {
    }

    /** Outcome of importing an offline result; {@code duplicate} is true when the same file was imported before. */
    public record ImportedAttemptResponse(
            String attemptId, String assignmentId, String quizId, String studentId, String status,
            double score, double maxScore, double percent, boolean passed, boolean late, boolean duplicate
    ) {
    }

    /** One hand-graded answer of an attempt: the question prompt, the learner's raw answer and its points. */
    public record ManualReviewItem(String questionId, String kind, String prompt, Object answer, double maxPoints,
            double awardedPoints, boolean needsManualGrade) {
    }

    /** The answers of one attempt a teacher grades by hand; {@code version} is the {@code expectedVersion} to send back. */
    public record ManualReviewResponse(String attemptId, String studentId, String status, long version,
            List<ManualReviewItem> items) {
    }

    /** Teacher grade for one answer awaiting manual review; {@code expectedVersion} guards concurrent graders. */
    public record ManualGradeRequest(
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.PositiveOrZero Double points,
            Long expectedVersion
    ) {
    }

    public record AttemptSyncRequest(
            @NotBlank String packageHash,
            String quizVersion,
            Map<String, Object> attempt,
            List<Map<String, Object>> events,
            Map<String, Object> client,
            Long expectedVersion,
            String operationId,
            String idempotencyKey
    ) {
        public AttemptSyncRequest(String packageHash, String quizVersion, Map<String, Object> attempt,
                                  List<Map<String, Object>> events, Map<String, Object> client) {
            this(packageHash, quizVersion, attempt, events, client, null, null, null);
        }
        public AttemptSyncRequest withIdempotencyKey(String key) {
            return new AttemptSyncRequest(packageHash, quizVersion, attempt, events, client,
                    expectedVersion, operationId, key);
        }
    }

    public record AttemptSyncResponse(String status, AttemptResponse serverAttempt, List<String> conflicts) {
    }

    public record StudentScoreItem(
            AssignmentResponse assignment,
            /** Null while a test result is held back until {@code resultsAvailableAt} (BUG-098). */
            Double bestScore,
            List<AttemptResponse> recentAttemptsTop3,
            OffsetDateTime resultsAvailableAt
    ) {
    }

    public record StudentScoreListResponse(
            List<StudentScoreItem> items,
            int page,
            int size,
            long totalItems,
            int totalPages,
            boolean hasNext
    ) {
        public StudentScoreListResponse(List<StudentScoreItem> items) {
            this(items, 0, items == null ? 0 : items.size(), items == null ? 0 : items.size(), 1, false);
        }
    }
}
