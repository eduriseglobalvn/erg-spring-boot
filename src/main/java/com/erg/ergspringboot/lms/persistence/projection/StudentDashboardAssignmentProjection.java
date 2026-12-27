package com.erg.ergspringboot.lms.persistence.projection;

import java.time.OffsetDateTime;

public record StudentDashboardAssignmentProjection(
        String assignmentId,
        String academicClassId,
        String quizId,
        String subjectId,
        String subjectName,
        String title,
        OffsetDateTime dueAt,
        String status,
        OffsetDateTime assignmentUpdatedAt,
        String latestAttemptId,
        String latestAttemptStatus,
        Double latestAttemptPercent,
        OffsetDateTime latestAttemptSubmittedAt,
        OffsetDateTime latestAttemptUpdatedAt,
        /** Latest handed-in attempt (a retake in progress keeps the last score); the dashboard average uses the same one. */
        Double handedInPercent,
        OffsetDateTime handedInAt,
        Integer maxDurationMinutes,
        String teacherName,
        /** Assignment kind chosen by the teacher: {@code training} or {@code testing}. */
        String kind,
        /** Questions listed on the quiz; null when it lists none. */
        Integer questionCount,
        /** Handed-in attempts of this student for the assignment. */
        Long attemptCount,
        Double handedInScore,
        Double handedInMaxScore,
        Integer handedInTotalQuestions,
        Boolean handedInLate,
        /** Answers saved so far on the latest attempt ("Đang làm 12/20"). */
        Integer latestAnsweredCount,
        Integer latestTotalQuestions,
        /** Correct answers on the best handed-in attempt, the one {@code bestPercent} comes from; null when it has no graded answer rows. */
        Long handedInCorrectCount,
        /** Best handed-in percent of this student for the assignment: the score that counts. */
        Double bestPercent,
        /** Assignment open time: with the duration it ends a "Kiểm tra" window that has no due date (BUG-098). */
        OffsetDateTime startAt,
        /** When the assignment was created; with startAt it gives the "assigned at" time of the student list. */
        OffsetDateTime createdAt
) {
    /** Projection without a creation time (tests, fallbacks). */
    public StudentDashboardAssignmentProjection(String assignmentId, String academicClassId, String quizId, String subjectId,
            String subjectName, String title, OffsetDateTime dueAt, String status, OffsetDateTime assignmentUpdatedAt,
            String latestAttemptId, String latestAttemptStatus, Double latestAttemptPercent,
            OffsetDateTime latestAttemptSubmittedAt, OffsetDateTime latestAttemptUpdatedAt,
            Double handedInPercent, OffsetDateTime handedInAt, Integer maxDurationMinutes, String teacherName, String kind,
            Integer questionCount, Long attemptCount, Double handedInScore, Double handedInMaxScore,
            Integer handedInTotalQuestions, Boolean handedInLate, Integer latestAnsweredCount, Integer latestTotalQuestions,
            Long handedInCorrectCount, Double bestPercent, OffsetDateTime startAt) {
        this(assignmentId, academicClassId, quizId, subjectId, subjectName, title, dueAt, status, assignmentUpdatedAt,
                latestAttemptId, latestAttemptStatus, latestAttemptPercent, latestAttemptSubmittedAt, latestAttemptUpdatedAt,
                handedInPercent, handedInAt, maxDurationMinutes, teacherName, kind, questionCount, attemptCount, handedInScore,
                handedInMaxScore, handedInTotalQuestions, handedInLate, latestAnsweredCount, latestTotalQuestions,
                handedInCorrectCount, bestPercent, startAt, null);
    }

    public StudentDashboardAssignmentProjection(String assignmentId, String academicClassId, String quizId, String subjectId,
            String subjectName, String title, OffsetDateTime dueAt, String status, OffsetDateTime assignmentUpdatedAt,
            String latestAttemptId, String latestAttemptStatus, Double latestAttemptPercent,
            OffsetDateTime latestAttemptSubmittedAt, OffsetDateTime latestAttemptUpdatedAt,
            Double handedInPercent, OffsetDateTime handedInAt) {
        this(assignmentId, academicClassId, quizId, subjectId, subjectName, title, dueAt, status, assignmentUpdatedAt,
                latestAttemptId, latestAttemptStatus, latestAttemptPercent, latestAttemptSubmittedAt, latestAttemptUpdatedAt,
                handedInPercent, handedInAt, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public StudentDashboardAssignmentProjection(String assignmentId, String academicClassId, String quizId, String subjectId,
            String subjectName, String title, OffsetDateTime dueAt, String status, OffsetDateTime assignmentUpdatedAt,
            String latestAttemptId, String latestAttemptStatus, Double latestAttemptPercent,
            OffsetDateTime latestAttemptSubmittedAt, OffsetDateTime latestAttemptUpdatedAt) {
        this(assignmentId, academicClassId, quizId, subjectId, subjectName, title, dueAt, status, assignmentUpdatedAt,
                latestAttemptId, latestAttemptStatus, latestAttemptPercent, latestAttemptSubmittedAt, latestAttemptUpdatedAt,
                null, null);
    }
}
