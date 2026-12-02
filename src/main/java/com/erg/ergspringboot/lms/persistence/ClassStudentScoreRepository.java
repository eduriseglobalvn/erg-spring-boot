package com.erg.ergspringboot.lms.persistence;

import com.erg.ergspringboot.lms.LmsStatePolicy;
import com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardAttemptProjection;
import com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardTopicProjection;
import com.erg.ergspringboot.lms.persistence.projection.ClassStudentScoreProjection;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Per-student scores for the class roster, by the same rule as the student's own dashboard: the score of an
 * assignment is the best handed-in attempt, the average is the mean of those. Kept out of
 * {@link AttemptRepository} to hold its size ceiling.
 */
public interface ClassStudentScoreRepository extends Repository<Attempt, String> {

    @Query("""
            select new com.erg.ergspringboot.lms.persistence.projection.ClassStudentScoreProjection(
                attempt.studentId,
                count(attempt.id),
                avg(attempt.percent)
            )
            from Attempt attempt
            join Assignment assignment
                on assignment.tenantId = attempt.tenantId
                and assignment.id = attempt.assignmentId
            where attempt.tenantId = :tenantId
              and assignment.academicClassId = :academicClassId
              and attempt.studentId in :studentIds
              and lower(attempt.status) in :completedStates
            """ + BestHandedInAttempt.OF_ATTEMPT + """
            group by attempt.studentId
            """)
    List<ClassStudentScoreProjection> summarizeClassStudentScores(String tenantId, String academicClassId,
            Collection<String> studentIds, Collection<String> completedStates);

    /** Uses the attempt state vocabulary owned by {@code LmsStatePolicy}. */
    default List<ClassStudentScoreProjection> summarizeClassStudentScores(String tenantId, String academicClassId,
            Collection<String> studentIds) {
        if (studentIds.isEmpty()) return List.of();
        return summarizeClassStudentScores(tenantId, academicClassId, studentIds, LmsStatePolicy.completedAttemptStates());
    }

    /** Every handed-in attempt of a class, newest first, for its score board. */
    @Query("""
            select new com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardAttemptProjection(
                attempt.id, attempt.studentId, assignment.id, assignment.title, quiz.id, quiz.title, topic.id, topic.name,
                attempt.score, attempt.maxScore, attempt.percent, attempt.status, attempt.startedAt, attempt.submittedAt,
                assignment.kind
            )
            from Attempt attempt
            join Assignment assignment
                on assignment.tenantId = attempt.tenantId
                and assignment.id = attempt.assignmentId
            left join Quiz quiz
                on quiz.tenantId = attempt.tenantId
                and quiz.id = attempt.quizId
            left join CurriculumTopic topic
                on topic.tenantId = attempt.tenantId
                and topic.id = quiz.categoryId
            where attempt.tenantId = :tenantId
              and assignment.academicClassId = :academicClassId
              and lower(attempt.status) in :completedStates
            order by attempt.submittedAt desc, attempt.id
            """)
    List<ClassScoreBoardAttemptProjection> findClassAttempts(String tenantId, String academicClassId,
            Collection<String> completedStates, Pageable pageable);

    /**
     * Every topic of the curriculum levels the class studies, before any attempt: the levels allocated to the class
     * ("Thêm môn vào trường") and the levels of the quizzes assigned to it, in curriculum order; archived topics left out.
     */
    @Query("""
            select new com.erg.ergspringboot.lms.persistence.projection.ClassScoreBoardTopicProjection(topic.id, topic.code, topic.name)
            from CurriculumTopic topic
            join CurriculumLevel topicLevel on topicLevel.tenantId = topic.tenantId and topicLevel.id = topic.levelId
            where topic.tenantId = :tenantId
              and lower(topic.status) <> 'archived'
              and (topic.levelId in (
                      select allocation.levelId from CurriculumClassSubjectAllocation allocation
                      where allocation.tenantId = :tenantId and allocation.academicClassId = :academicClassId)
                   or topic.levelId in (
                      select quiz.levelId from Assignment assignment
                      join Quiz quiz on quiz.tenantId = assignment.tenantId and quiz.id = assignment.quizId
                      where assignment.tenantId = :tenantId and assignment.academicClassId = :academicClassId))
            order by topicLevel.sortOrder, topicLevel.id, topic.sortOrder, topic.code
            """)
    List<ClassScoreBoardTopicProjection> findClassTopics(String tenantId, String academicClassId, Pageable pageable);
}
