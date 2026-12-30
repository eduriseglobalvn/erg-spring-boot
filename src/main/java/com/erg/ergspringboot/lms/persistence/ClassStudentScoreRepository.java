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

    /**
     * An attempt counts for the class its student received the assignment in (a group assignment spans classes, BUG-033);
     * a student without a recipient row (legacy class assignment) counts for the assignment's class. The class's hidden
     * test student (Student.preview) and suspended students never count.
     * {@code :classAssignmentIds} is {@link #CLASS_ASSIGNMENT_IDS} read first: with the ids in hand Postgres starts from the
     * class's attempts. Without them it filtered by class last, after checking every handed-in attempt of the tenant for a
     * test student (largest class on production: 185 ms and 169,325 blocks; 45 ms and 48,688 with the ids).
     */
    String IN_RECIPIENT_CLASS = """
              and attempt.assignmentId in :classAssignmentIds
              and (assignment.academicClassId = :academicClassId or assignment.id in (
                  select scoped.assignmentId from AssignmentRecipient scoped
                  where scoped.tenantId = :tenantId and scoped.classId = :academicClassId))
              and (exists (select 1 from AssignmentRecipient own
                      where own.assignmentId = assignment.id and own.studentId = attempt.studentId
                        and own.classId = :academicClassId)
                   or (assignment.academicClassId = :academicClassId and not exists (select 1 from AssignmentRecipient anyRow
                      where anyRow.assignmentId = assignment.id and anyRow.studentId = attempt.studentId)))
              and not exists (select 1 from Student previewStudent
                  where previewStudent.tenantId = attempt.tenantId
                    and (previewStudent.preview = true or upper(coalesce(previewStudent.status, '')) = 'INACTIVE')
                    and (previewStudent.id = attempt.studentId or previewStudent.authUserId = attempt.studentId))
            """;

    /** The assignments a class has work in: its own and group assignments with a recipient of the class. */
    String CLASS_ASSIGNMENT_IDS = """
            select assignment.id from Assignment assignment
            where assignment.tenantId = :tenantId
              and (assignment.academicClassId = :academicClassId or assignment.id in (
                  select scoped.assignmentId from AssignmentRecipient scoped
                  where scoped.tenantId = :tenantId and scoped.classId = :academicClassId))
            """;

    @Query(CLASS_ASSIGNMENT_IDS)
    List<String> findClassAssignmentIds(String tenantId, String academicClassId);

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
              and attempt.studentId in :studentIds
              and lower(attempt.status) in :completedStates
            """ + IN_RECIPIENT_CLASS + BestHandedInAttempt.OF_ATTEMPT + """
            group by attempt.studentId
            """)
    List<ClassStudentScoreProjection> summarizeClassStudentScores(String tenantId, String academicClassId,
            Collection<String> classAssignmentIds, Collection<String> studentIds, Collection<String> completedStates);

    /** Uses the attempt state vocabulary owned by {@code LmsStatePolicy}. */
    default List<ClassStudentScoreProjection> summarizeClassStudentScores(String tenantId, String academicClassId,
            Collection<String> studentIds) {
        if (studentIds.isEmpty()) return List.of();
        List<String> classAssignmentIds = findClassAssignmentIds(tenantId, academicClassId);
        if (classAssignmentIds.isEmpty()) return List.of();
        return summarizeClassStudentScores(tenantId, academicClassId, classAssignmentIds, studentIds,
                LmsStatePolicy.completedAttemptStates());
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
              and lower(attempt.status) in :completedStates
            """ + IN_RECIPIENT_CLASS + """
            order by attempt.submittedAt desc, attempt.id
            """)
    List<ClassScoreBoardAttemptProjection> findClassAttempts(String tenantId, String academicClassId,
            Collection<String> classAssignmentIds, Collection<String> completedStates, Pageable pageable);

    /** Reads the class's assignment ids first; see {@link #IN_RECIPIENT_CLASS}. */
    default List<ClassScoreBoardAttemptProjection> findClassAttempts(String tenantId, String academicClassId,
            Collection<String> completedStates, Pageable pageable) {
        List<String> classAssignmentIds = findClassAssignmentIds(tenantId, academicClassId);
        if (classAssignmentIds.isEmpty()) return List.of();
        return findClassAttempts(tenantId, academicClassId, classAssignmentIds, completedStates, pageable);
    }

    /**
     * Every topic of the curriculum levels the class studies, before any attempt: the levels allocated to the class
     * ("Thêm môn vào trường") and the levels of the quizzes assigned to it, in curriculum order; archived topics left out.
     * A topic made only to hold a question set (no KCT row of that name, no lesson) is left out too, unless its level has no
     * taught topic at all; the board still shows it by name once a student hands in one of its quizzes.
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
                      where assignment.tenantId = :tenantId and (assignment.academicClassId = :academicClassId
                          or assignment.id in (select recipient.assignmentId from AssignmentRecipient recipient
                              where recipient.tenantId = :tenantId and recipient.classId = :academicClassId))))
              and (exists (select 1 from CurriculumProgramRow row
                        join CurriculumProgram program on program.tenantId = row.tenantId and program.id = row.programId
                        where row.tenantId = topic.tenantId and program.levelId = topic.levelId
                          and lower(trim(row.topic)) = lower(trim(topic.name)))
                   or exists (select 1 from TopicContentItem content
                        where content.tenantId = topic.tenantId and content.topicId = topic.id
                          and lower(content.status) <> 'archived')
                   or not exists (select 1 from CurriculumTopic taught
                        where taught.tenantId = topic.tenantId and taught.levelId = topic.levelId
                          and lower(taught.status) <> 'archived' and (exists (select 1 from CurriculumProgramRow row
                        join CurriculumProgram program on program.tenantId = row.tenantId and program.id = row.programId
                        where row.tenantId = taught.tenantId and program.levelId = taught.levelId
                          and lower(trim(row.topic)) = lower(trim(taught.name)))
                   or exists (select 1 from TopicContentItem content
                        where content.tenantId = taught.tenantId and content.topicId = taught.id
                          and lower(content.status) <> 'archived'))))
            order by topicLevel.sortOrder, topicLevel.id, topic.sortOrder, topic.code
            """)
    List<ClassScoreBoardTopicProjection> findClassTopics(String tenantId, String academicClassId, Pageable pageable);
}
