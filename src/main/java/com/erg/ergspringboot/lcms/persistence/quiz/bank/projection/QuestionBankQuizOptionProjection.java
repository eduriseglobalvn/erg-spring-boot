package com.erg.ergspringboot.lcms.persistence.quiz.bank.projection;

import java.util.List;
import java.time.OffsetDateTime;

public record QuestionBankQuizOptionProjection(
        String id,
        String title,
        String status,
        String kind,
        String subjectId,
        String levelId,
        String categoryId,
        List<String> questionIds,
        String ownerUserId,
        OffsetDateTime updatedAt,
        /** Questions in the active published version; editor-authored quizzes link none in lms_quiz_questions. */
        Long publishedQuestionCount,
        /** "teacher" for a quiz a teacher built for their own classes. */
        String portal,
        String ownerName,
        /** Set while the owning teacher shares the quiz with the tenant's other teachers. */
        OffsetDateTime sharedAt,
        /** "Bài tập ngoài KCT" (BUG-034). */
        Boolean offCurriculum,
        String collectionLabel
) {
    public QuestionBankQuizOptionProjection(String id, String title, String status, String kind, String subjectId,
            String levelId, String categoryId, List<String> questionIds, String ownerUserId, OffsetDateTime updatedAt,
            Long publishedQuestionCount, String portal, String ownerName, OffsetDateTime sharedAt) {
        this(id, title, status, kind, subjectId, levelId, categoryId, questionIds, ownerUserId, updatedAt,
                publishedQuestionCount, portal, ownerName, sharedAt, false, null);
    }

    public QuestionBankQuizOptionProjection(String id, String title, String status, String kind, String subjectId,
            String levelId, String categoryId, List<String> questionIds, String ownerUserId, OffsetDateTime updatedAt,
            Long publishedQuestionCount) {
        this(id, title, status, kind, subjectId, levelId, categoryId, questionIds, ownerUserId, updatedAt,
                publishedQuestionCount, null, null, null, false, null);
    }

    public QuestionBankQuizOptionProjection(String id, String title, String status, String kind, String subjectId,
            String levelId, String categoryId, List<String> questionIds, String ownerUserId, OffsetDateTime updatedAt) {
        this(id, title, status, kind, subjectId, levelId, categoryId, questionIds, ownerUserId, updatedAt, null, null, null, null, false, null);
    }
}
