package com.erg.ergspringboot.lcms.persistence.quiz.bank;

import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionUsageCountProjection;
import com.erg.ergspringboot.lcms.persistence.quiz.authoring.projection.QuizSummaryProjection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuizRepository extends JpaRepository<Quiz, String> {

    List<Quiz> findByTenantIdOrderByUpdatedAtDesc(String tenantId);

    List<Quiz> findByTenantIdAndStatusIgnoreCaseOrderByUpdatedAtDesc(String tenantId, String status);

    java.util.Optional<Quiz> findByIdAndTenantId(String id, String tenantId);

    java.util.Optional<Quiz> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);

    @Query("""
            select count(q.id)
            from Quiz q
            where q.tenantId = :tenantId
              and q.subjectId = :subjectId
              and q.deletedAt is null
            """)
    long countImpactByTenantAndSubject(@Param("tenantId") String tenantId, @Param("subjectId") String subjectId);

    @Query("""
            select count(q.id)
            from Quiz q
            where q.tenantId = :tenantId
              and q.levelId = :levelId
              and q.deletedAt is null
            """)
    long countImpactByTenantAndLevel(@Param("tenantId") String tenantId, @Param("levelId") String levelId);

    @Query(
            value = """
                    select count(q.id)
                    from lms_quizzes q
                    where q.tenant_id = :tenantId
                      and q.deleted_at is null
                      and (
                          q.category_id = :topicId
                          or jsonb_exists(coalesce(q.topic_ids, '[]'::jsonb), :topicId)
                      )
                    """,
            nativeQuery = true
    )
    long countImpactByTenantAndTopic(@Param("tenantId") String tenantId, @Param("topicId") String topicId);

    @Query(
            value = """
                    select new com.erg.ergspringboot.lcms.persistence.quiz.authoring.projection.QuizSummaryProjection(
                        q.id,
                        q.title,
                        q.subtitle,
                        q.kind,
                        q.status,
                        q.subjectId,
                        q.levelId,
                        q.categoryId,
                        q.questionIds,
                        q.updatedAt,
                        q.offCurriculum
                    )
                    from Quiz q
                    where q.tenantId = :tenantId
                    and q.deletedAt is null
                    and lower(coalesce(q.title, '')) like concat('%', :search, '%')
                    and (:subjectId is null or q.subjectId = :subjectId)
                    and (:levelId is null or q.levelId = :levelId)
                    and (:categoryId is null or q.categoryId = :categoryId)
                    and (:status is null or lower(q.status) = :status)
                    and (:kind is null or lower(q.kind) = :kind)
                    and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
                    order by q.updatedAt desc, q.id asc
                    """,
            countQuery = """
                    select count(q.id)
                    from Quiz q
                    where q.tenantId = :tenantId
                    and q.deletedAt is null
                    and lower(coalesce(q.title, '')) like concat('%', :search, '%')
                    and (:subjectId is null or q.subjectId = :subjectId)
                    and (:levelId is null or q.levelId = :levelId)
                    and (:categoryId is null or q.categoryId = :categoryId)
                    and (:status is null or lower(q.status) = :status)
                    and (:kind is null or lower(q.kind) = :kind)
                    and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
                    """
    )
    Page<QuizSummaryProjection> findQuizSummaries(
            @Param("tenantId") String tenantId,
            @Param("search") String search,
            @Param("subjectId") String subjectId,
            @Param("levelId") String levelId,
            @Param("categoryId") String categoryId,
            @Param("status") String status,
            @Param("kind") String kind,
            @Param("viewerUserId") String viewerUserId,
            Pageable pageable
    );

    @Query(
            value = """
                    select new com.erg.ergspringboot.lcms.persistence.quiz.authoring.projection.QuizSummaryProjection(
                        q.id,
                        q.title,
                        q.subtitle,
                        q.kind,
                        q.status,
                        q.subjectId,
                        q.levelId,
                        q.categoryId,
                        q.questionIds,
                        q.updatedAt,
                        q.offCurriculum
                    )
                    from Quiz q
                    where q.tenantId = :tenantId
                    and q.deletedAt is null
                    and (:subjectId is null or q.subjectId = :subjectId)
                    and (:levelId is null or q.levelId = :levelId)
                    and (:categoryId is null or q.categoryId = :categoryId)
                    and (:status is null or lower(q.status) = :status)
                    and (:kind is null or lower(q.kind) = :kind)
                    and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
                    order by q.updatedAt desc, q.id asc
                    """,
            countQuery = """
                    select count(q.id)
                    from Quiz q
                    where q.tenantId = :tenantId
                    and q.deletedAt is null
                    and (:subjectId is null or q.subjectId = :subjectId)
                    and (:levelId is null or q.levelId = :levelId)
                    and (:categoryId is null or q.categoryId = :categoryId)
                    and (:status is null or lower(q.status) = :status)
                    and (:kind is null or lower(q.kind) = :kind)
                    and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
                    """
    )
    Page<QuizSummaryProjection> findQuizSummariesWithoutSearch(
            @Param("tenantId") String tenantId,
            @Param("subjectId") String subjectId,
            @Param("levelId") String levelId,
            @Param("categoryId") String categoryId,
            @Param("status") String status,
            @Param("kind") String kind,
            @Param("viewerUserId") String viewerUserId,
            Pageable pageable
    );

    @Query("""
            select new com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection(
                q.id,
                q.title,
                q.status,
                q.kind,
                q.subjectId,
                q.levelId,
                q.categoryId,
                q.questionIds,
                q.ownerUserId,
                q.updatedAt,
                (select count(v) from QuizVersionQuestion v, QuizVersion qv
                    where qv.id = v.quizVersionId and qv.quizId = q.id and qv.tenantId = q.tenantId and qv.isActive = true),
                q.portal,
                (select u.fullName from User u where u.id = q.ownerUserId),
                q.sharedAt,
                q.offCurriculum,
                q.collectionLabel
            )
            from Quiz q
            where q.tenantId = :tenantId
            and q.deletedAt is null
            and (:search is null or lower(coalesce(q.title, '')) like lower(concat('%', :search, '%')))
            and (:subjectId is null or q.subjectId = :subjectId)
            and (:levelId is null or q.levelId = :levelId)
            and (:categoryId is null or q.categoryId = :categoryId)
            and lower(q.status) = :status
            and (:kind is null or lower(q.kind) = :kind)
            and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
            order by q.updatedAt desc, q.id asc
            """)
    List<QuestionBankQuizOptionProjection> findQuestionBankQuizOptions(
            @Param("tenantId") String tenantId,
            @Param("search") String search,
            @Param("subjectId") String subjectId,
            @Param("levelId") String levelId,
            @Param("categoryId") String categoryId,
            @Param("status") String status,
            @Param("kind") String kind,
            @Param("viewerUserId") String viewerUserId,
            Pageable pageable
    );

    @Query("""
            select new com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection(
                q.id,
                q.title,
                q.status,
                q.kind,
                q.subjectId,
                q.levelId,
                q.categoryId,
                q.questionIds,
                q.ownerUserId,
                q.updatedAt,
                (select count(v) from QuizVersionQuestion v, QuizVersion qv
                    where qv.id = v.quizVersionId and qv.quizId = q.id and qv.tenantId = q.tenantId and qv.isActive = true),
                q.portal,
                (select u.fullName from User u where u.id = q.ownerUserId),
                q.sharedAt,
                q.offCurriculum,
                q.collectionLabel
            )
            from Quiz q
            where q.tenantId = :tenantId
            and q.deletedAt is null
            and (:subjectId is null or q.subjectId = :subjectId)
            and (:levelId is null or q.levelId = :levelId)
            and (:categoryId is null or q.categoryId = :categoryId)
            and lower(q.status) = :status
            and (:kind is null or lower(q.kind) = :kind)
            and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
            order by q.updatedAt desc, q.id asc
            """)
    List<QuestionBankQuizOptionProjection> findQuestionBankQuizOptionsWithoutSearch(
            @Param("tenantId") String tenantId,
            @Param("subjectId") String subjectId,
            @Param("levelId") String levelId,
            @Param("categoryId") String categoryId,
            @Param("status") String status,
            @Param("kind") String kind,
            @Param("viewerUserId") String viewerUserId,
            Pageable pageable
    );

    @Query("""
            select new com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection(
                q.id,
                q.title,
                q.status,
                q.kind,
                q.subjectId,
                q.levelId,
                q.categoryId,
                q.questionIds,
                q.ownerUserId,
                q.updatedAt,
                (select count(v) from QuizVersionQuestion v, QuizVersion qv
                    where qv.id = v.quizVersionId and qv.quizId = q.id and qv.tenantId = q.tenantId and qv.isActive = true),
                q.portal,
                (select u.fullName from User u where u.id = q.ownerUserId),
                q.sharedAt,
                q.offCurriculum,
                q.collectionLabel
            )
            from Quiz q
            where q.tenantId = :tenantId
            and q.deletedAt is null
            and (:search is null or lower(coalesce(q.title, '')) like lower(concat('%', :search, '%')))
            and (:subjectId is null or q.subjectId = :subjectId)
            and (:levelId is null or q.levelId = :levelId)
            and (:categoryId is null or q.categoryId = :categoryId)
            and (:kind is null or lower(q.kind) = :kind)
            and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
            order by q.updatedAt desc, q.id asc
            """)
    List<QuestionBankQuizOptionProjection> findQuestionBankQuizOptionsWithoutStatus(
            @Param("tenantId") String tenantId,
            @Param("search") String search,
            @Param("subjectId") String subjectId,
            @Param("levelId") String levelId,
            @Param("categoryId") String categoryId,
            @Param("kind") String kind,
            @Param("viewerUserId") String viewerUserId,
            Pageable pageable
    );

    @Query("""
            select new com.erg.ergspringboot.lcms.persistence.quiz.bank.projection.QuestionBankQuizOptionProjection(
                q.id,
                q.title,
                q.status,
                q.kind,
                q.subjectId,
                q.levelId,
                q.categoryId,
                q.questionIds,
                q.ownerUserId,
                q.updatedAt,
                (select count(v) from QuizVersionQuestion v, QuizVersion qv
                    where qv.id = v.quizVersionId and qv.quizId = q.id and qv.tenantId = q.tenantId and qv.isActive = true),
                q.portal,
                (select u.fullName from User u where u.id = q.ownerUserId),
                q.sharedAt,
                q.offCurriculum,
                q.collectionLabel
            )
            from Quiz q
            where q.tenantId = :tenantId
            and q.deletedAt is null
            and (:subjectId is null or q.subjectId = :subjectId)
            and (:levelId is null or q.levelId = :levelId)
            and (:categoryId is null or q.categoryId = :categoryId)
            and (:kind is null or lower(q.kind) = :kind)
            and (:viewerUserId is null or q.portal is null or q.portal <> 'teacher' or q.ownerUserId = :viewerUserId or q.sharedAt is not null)
            order by q.updatedAt desc, q.id asc
            """)
    List<QuestionBankQuizOptionProjection> findQuestionBankQuizOptionsWithoutStatusAndSearch(
            @Param("tenantId") String tenantId,
            @Param("subjectId") String subjectId,
            @Param("levelId") String levelId,
            @Param("categoryId") String categoryId,
            @Param("kind") String kind,
            @Param("viewerUserId") String viewerUserId,
            Pageable pageable
    );

    @Query(
            value = """
                    select question_ref.question_id as questionId, count(distinct quiz.id) as usageCount
                    from lms_quizzes quiz
                    join lateral jsonb_array_elements_text(coalesce(quiz.question_ids, '[]'::jsonb)) as question_ref(question_id)
                        on true
                    where quiz.tenant_id = :tenantId
                    and question_ref.question_id in (:questionIds)
                    group by question_ref.question_id
                    """,
            nativeQuery = true
    )
    List<QuestionUsageCountProjection> countQuestionUsageByQuestionIds(
            @Param("tenantId") String tenantId,
            @Param("questionIds") List<String> questionIds
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("""
            update Quiz q set q.deletedAt = :now, q.status = 'deleted'
            where q.portal = 'teacher' and q.deletedAt is null
            and q.ownerUserId in (select u.id from User u where upper(u.status) in ('BLOCKED', 'BANNED', 'INACTIVE', 'DELETED'))
            """)
    int softDeleteTeacherQuizzesOfLockedOwners(@Param("now") java.time.OffsetDateTime now);
}
