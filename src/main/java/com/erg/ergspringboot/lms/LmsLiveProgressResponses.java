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

    /** Activity of one student's latest attempt; times are ISO-8601 instants, null when it never happened. */
    public record StudentActivity(String studentId, String attemptId, String status, String startedAt,
                                  String submittedAt, int opens, int tabLeaves, long awayMs, String lastOpenedAt,
                                  String lastClosedAt, String leftAt, List<AttemptActivityEntry> log) {
    }

    /**
     * {@code type}: open, hide, back (returned to the tab after {@code ms}), close (page closed), drop (connection
     * lost), answer ({@code question} number and its {@code mark}: c right, w wrong, p to grade by hand), submit.
     */
    public record AttemptActivityEntry(String type, String at, Integer question, String mark, Long ms) {
    }
}
