package com.erg.ergspringboot.lms;

import com.erg.ergspringboot.lms.LmsAcademicRecordResponses.StudentRemarkResponse;
import java.time.OffsetDateTime;
import java.util.List;

/** The class score board: the roster and every handed-in attempt; the client folds them into its two tables. */
public final class LmsClassScoreBoardResponses {
    private LmsClassScoreBoardResponses() {
    }

    public record ClassScoreBoardResponse(String classId, String className, List<ScoreBoardStudent> students,
            List<ScoreBoardAttempt> attempts, boolean truncated, boolean rosterTruncated, List<ScoreBoardTopic> topics,
            List<StudentRemarkResponse> remarks) {
        public ClassScoreBoardResponse {
            // An entry cached before topics existed reads back without them.
            topics = topics == null ? List.of() : topics;
            remarks = remarks == null ? List.of() : remarks;
        }

        /** Remarks are added after the cache, so the cached board never holds them. */
        public ClassScoreBoardResponse withRemarks(List<StudentRemarkResponse> remarks) {
            return new ClassScoreBoardResponse(classId, className, students, attempts, truncated, rosterTruncated, topics, remarks);
        }
    }

    /** A curriculum topic of the class, in curriculum order; listed even before anyone attempts it. */
    public record ScoreBoardTopic(String id, String code, String name) {
    }

    public record ScoreBoardStudent(String id, String studentCode, String fullName) {
    }

    public record ScoreBoardAttempt(String id, String studentId, String assignmentId, String assignmentTitle, String quizId,
            String quizTitle, String topicId, String topicName, Double score, Double maxScore, Double percent, String status,
            OffsetDateTime startedAt, OffsetDateTime submittedAt, Integer durationSeconds, String assignmentKind) {
    }
}
