package com.erg.ergspringboot.lms.internal.practice;

import java.util.List;

/** REST shapes of {@code /api/v1/lms/practice}, the contract of the ERG Practice desktop app. Times are ISO-8601 instants. */
public final class PracticeDtos {

    private PracticeDtos() { }

    public record CreatePracticeAssignmentsRequest(List<String> classIds, String examId, String examTitle, String app,
                                                   Integer taskCount, Integer passScore, String kind, String title, String openAt,
                                                   String dueAt) { }

    /** Absent fields stay as they are; {@code dueAt: ""} removes the deadline. */
    public record UpdatePracticeAssignmentRequest(String title, String dueAt, Boolean closed) { }

    public record PracticeAssignment(String id, String classId, String className, String examId, String title, String app,
                                     int taskCount, int passScore, String kind, String openAt, String dueAt, boolean closed,
                                     String assignedBy, String createdAt, int studentCount, int submittedCount, int passedCount) { }

    /** Scores, passed, lastSubmittedAt and late are null until the student hands in. */
    public record PracticeStudentProgress(String studentId, String studentName, int attemptCount, Integer bestScore,
                                          Integer latestScore, Integer countedScore, Boolean passed, String lastSubmittedAt,
                                          Boolean late, boolean retakeGranted) { }

    public record PracticeProgress(PracticeAssignment assignment, List<PracticeStudentProgress> students) { }

    public record PracticeTaskResult(String taskId, Integer projectIndex, Integer taskIndex, String skill, String text,
                                     Boolean correct, String reason) { }

    /** {@code submittedAt} is when the server received it; startedAt and finishedAt are the clock of the student's PC. */
    public record PracticeAttempt(String id, String clientAttemptId, String startedAt, String finishedAt, String submittedAt,
                                  int durationSeconds, int score, boolean passed, int correctCount, int taskCount, boolean late,
                                  List<PracticeTaskResult> tasks) { }

    public record PracticeRetakeGrant(String studentId, boolean retakeGranted) { }

    /** {@code retakeGranted}: a teacher gave one more hand-in on a test and it is not used yet. */
    public record MyPracticeAssignment(String id, String examId, String title, String app, String kind, String teacherName,
                                       String className, String openAt, String dueAt, boolean closed, int taskCount, int passScore,
                                       int attemptCount, Integer bestScore, Integer latestScore, boolean retakeGranted) { }

    public record SubmitPracticeAttemptRequest(String clientAttemptId, String startedAt, String finishedAt, Integer durationSeconds,
                                               Integer score, Boolean passed, Integer correctCount, Integer taskCount,
                                               List<PracticeTaskResult> tasks) { }

    public record SubmitPracticeAttemptResponse(String id, boolean late, int attemptCount, Integer bestScore, Integer latestScore) { }
}
