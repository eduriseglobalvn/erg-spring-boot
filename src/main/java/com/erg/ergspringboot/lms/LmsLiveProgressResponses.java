package com.erg.ergspringboot.lms;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Teacher-only reads behind the live progress page. They carry answer keys: never return them to a student. */
public final class LmsLiveProgressResponses {

    private LmsLiveProgressResponses() {
    }

    /** Every quiz version a student of the assignment is on, and each student's latest answers. */
    public record LiveProgressQuestions(List<VersionQuestions> versions, List<StudentAnswers> attempts) {
    }

    public record VersionQuestions(String quizVersionId, List<QuestionDigest> questions) {
    }

    /** {@code number} is the 1-based position in the published package, not the student's shuffled order. */
    public record QuestionDigest(int number, String questionId, String kind, String gradingPolicy, BigDecimal points,
                                 Map<String, Object> body, Map<String, Object> answerKey) {
    }

    /** Latest attempt of one student: the running one, else the latest hand-in. Answers keyed by question id. */
    public record StudentAnswers(String studentId, String attemptId, String quizVersionId, String status,
                                 Map<String, Object> answers) {
    }

    /**
     * Activity and answers of one attempt (the latest unless one is asked for); times are ISO-8601 instants, null when
     * it never happened. {@code questions} is that attempt's version in package order, with keys, for the review;
     * {@code questionMs} is visible time per runtime question id; {@code device} phone, tablet or desktop of the latest
     * open. {@code canGrantRetake}: a testing assignment whose attempt is used up and no retake is pending.
     */
    public record StudentActivity(String studentId, String attemptId, String status, String startedAt,
                                  String submittedAt, int opens, int tabLeaves, long awayMs, String lastOpenedAt,
                                  String lastClosedAt, String leftAt, List<AttemptActivityEntry> log,
                                  String quizVersionId, Map<String, Object> answers, List<QuestionDigest> questions,
                                  Map<String, Long> questionMs, String device, boolean canGrantRetake,
                                  Map<String, Integer> integrity) {
    }

    /**
     * {@code type}: open, hide, back (returned to the tab after {@code ms}), close (page closed), drop (connection
     * lost), answer ({@code question} number and its {@code mark}: c right, w wrong, p to grade by hand), submit.
     * {@code device} (phone, tablet, desktop) only on open entries that had the hint.
     */
    public record AttemptActivityEntry(String type, String at, Integer question, String mark, Long ms, String device) {
    }

    /** Students to remind; only recipients who have not handed in get a notification. */
    public record ReminderRequest(List<String> studentIds) {
    }

    /** {@code status}: sent, rate_limited (reminded under 10 minutes ago, see {@code remindedAt}) or skipped. */
    public record ReminderResult(String studentId, String status, String remindedAt) {
    }

    public record ReminderResponse(List<ReminderResult> results) {
    }

    /** Last reminder per student id, ISO-8601. */
    public record Reminders(Map<String, String> remindedAt) {
    }

    /** One extra attempt granted on a testing assignment, with who granted it and when. */
    public record RetakeGrant(String assignmentId, String studentId, String grantedBy, String grantedAt) {
    }
}
