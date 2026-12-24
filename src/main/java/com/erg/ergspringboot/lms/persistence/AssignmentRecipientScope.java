package com.erg.ergspringboot.lms.persistence;

/** JPQL for "student is a recipient of the assignment": saved recipient rows, else the class roster (BUG-D-003). Needs aliases assignment and student. */
final class AssignmentRecipientScope {
    static final String RECIPIENT_OF_ASSIGNMENT = """
            and (exists (
                    select 1 from AssignmentRecipient recipient
                    where recipient.tenantId = assignment.tenantId
                      and recipient.assignmentId = assignment.id
                      and recipient.studentId = student.id)
                or (student.academicClassId = assignment.academicClassId
                    and lower(coalesce(assignment.recipientMode, 'class')) = 'class'
                    and not exists (
                        select 1 from AssignmentRecipient anyRecipient
                        where anyRecipient.tenantId = assignment.tenantId
                          and anyRecipient.assignmentId = assignment.id)))
            """;

    /** Every lms_assignments column the list needs; the student_ids snapshot is replaced by null so it never leaves the database. */
    private static final String LIST_COLUMNS = """
            assignment.id, assignment.created_at, assignment.updated_at, assignment.tenant_id, assignment.academic_class_id,
            assignment.quiz_id, assignment.subject_id, cast(null as jsonb) as student_ids, assignment.due_at,
            assignment.teacher_note, assignment.status, assignment.assigned_by, assignment.recipient_mode, assignment.title,
            assignment.attempt_limit, assignment.max_duration_minutes, assignment.offline_allowed, assignment.start_at,
            assignment.idempotency_key, assignment.recipient_count, assignment.record_version, assignment.kind
            """;

    /**
     * Native branches of the student assignment list (alias assignment; params tenantId, studentId, academicClassId). Saved recipient
     * rows win; an assignment without rows falls back to the class, then to the legacy student_ids snapshot. The OR is split into
     * two UNION ALL branches (the second excludes the class) so the class index and idx_lms_assignments_student_ids_gin apply.
     */
    static final String STUDENT_ASSIGNMENTS_SQL = """
            select\s""" + LIST_COLUMNS + """
            from lms_assignments assignment
            join assignment_recipients recipient
              on recipient.tenant_id = assignment.tenant_id
             and recipient.assignment_id = assignment.id
             and recipient.student_id = :studentId
            where assignment.tenant_id = :tenantId

            union all

            select\s""" + LIST_COLUMNS + """
            from lms_assignments assignment
            where assignment.tenant_id = :tenantId
              and assignment.academic_class_id = :academicClassId
              and not exists (select 1 from assignment_recipients r
                              where r.tenant_id = assignment.tenant_id and r.assignment_id = assignment.id)

            union all

            select\s""" + LIST_COLUMNS + """
            from lms_assignments assignment
            where assignment.tenant_id = :tenantId
              and assignment.student_ids @> jsonb_build_array(cast(:studentId as text))
              and assignment.academic_class_id is distinct from cast(:academicClassId as varchar)
              and not exists (select 1 from assignment_recipients r
                              where r.tenant_id = assignment.tenant_id and r.assignment_id = assignment.id)
            """;

    /**
     * Visibility + recipient half of {@link #VISIBLE_ASSIGNMENT_PREDICATE} (alias assignment; params studentId, academicClassId, authUserId).
     * The class branch accepts the primary class or any class with an ENROLLED lms_student_enrollments row, because the
     * student dashboard lists the assignments of every enrolled class.
     */
    private static final String VISIBLE_TO_LEARNER = """
                  and lower(assignment.status) in ('assigned', 'active', 'published')
                  and (exists (select 1 from assignment_recipients recipient
                               where recipient.tenant_id = assignment.tenant_id
                                 and recipient.assignment_id = assignment.id
                                 and recipient.student_id = cast(:studentId as varchar))
                       or (not exists (select 1 from assignment_recipients r
                                       where r.tenant_id = assignment.tenant_id and r.assignment_id = assignment.id)
                           and (assignment.academic_class_id = cast(:academicClassId as varchar)
                                or exists (select 1 from lms_student_enrollments enrollment
                                           where enrollment.tenant_id = assignment.tenant_id
                                             and enrollment.student_id = cast(:studentId as varchar)
                                             and enrollment.class_id = assignment.academic_class_id
                                             and upper(enrollment.status) = 'ENROLLED')
                                or (cast(:studentId as text) is not null
                                    and assignment.student_ids @> jsonb_build_array(cast(:studentId as text)))
                                or (cast(:authUserId as text) is not null
                                    and assignment.student_ids @> jsonb_build_array(cast(:authUserId as text))))))
            """;

    /**
     * The system bank "Tự ôn" draws on (BUG-035): published, non-test quizzes placed in the curriculum (subject + Module + topic),
     * not a teacher's own quiz. A "Bài tập ngoài KCT" package (BUG-034) is never open for practice. A quiz a test assignment
     * uses is closed only until that test's window ends (the {@code LmsResultRelease} moment, when its key is out anyway);
     * a test with no end keeps it closed. Before, one test anywhere hid the topic from every class for good (#278).
     * Ignores the class and the topic switch, so the admin topic screen counts it too (BUG-050). Param tenantId.
     */
    static final String SELF_PRACTICE_BANK_SQL = """
            select q.id from lms_quizzes q
            where q.tenant_id = :tenantId and q.deleted_at is null and coalesce(q.kind, 'train') <> 'test'
              and (q.portal is null or q.portal <> 'teacher')
              and not q.off_curriculum
              and q.subject_id is not null and q.level_id is not null and q.category_id is not null
              and exists (select 1 from curriculum_topics t where t.tenant_id = q.tenant_id and t.id = q.category_id)
              and exists (select 1 from quiz_versions v where v.tenant_id = q.tenant_id and v.quiz_id = q.id and v.is_active)
              and not exists (
                select 1 from lms_assignments test
                where test.tenant_id = :tenantId and test.kind = 'testing'
                  and coalesce(test.due_at,
                               case when test.max_duration_minutes > 0
                                    then test.start_at + test.max_duration_minutes * interval '1 minute' end,
                               'infinity') + interval '90 seconds' > now()
                  and (test.quiz_id = q.id
                       or exists (select 1 from assignment_resources r
                                  where r.tenant_id = test.tenant_id and r.assignment_id = test.id and r.quiz_id = q.id)))
            """;

    /**
     * "Tự ôn" of one learner: the bank quizzes of a topic the admin left on (BUG-050), for a (subject, Module) the learner's
     * class studies. A class with no allocation falls back to every bank quiz of the tenant.
     * Params tenantId, academicClassId (null = no class: the fallback).
     */
    static final String SELF_PRACTICE_QUIZ_IDS_SQL = SELF_PRACTICE_BANK_SQL + """
              and not exists (select 1 from curriculum_topics h
                              where h.tenant_id = q.tenant_id and h.id = q.category_id and h.self_practice_hidden)
              and (exists (select 1 from curriculum_class_subject_allocations a
                           where a.tenant_id = q.tenant_id and a.academic_class_id = :academicClassId
                             and a.subject_id = q.subject_id and a.level_id = q.level_id)
                   or not exists (select 1 from curriculum_class_subject_allocations a
                                  where a.tenant_id = q.tenant_id and a.academic_class_id = :academicClassId and a.level_id is not null))
            """;

    /**
     * One exists for "a visible assignment distributes this quiz to this learner": the same recipient rule as
     * {@link #STUDENT_ASSIGNMENTS_SQL} and {@code LmsAssignmentAccessPolicy.isRecipient} (recipient rows win; without rows the
     * class or the legacy student_ids snapshot), the same visibility as {@code LmsStatePolicy.assignmentIsVisible}.
     * Params tenantId, quizId, assignmentId (null = any assignment), studentId, academicClassId, authUserId (null when unlinked).
     */
    static final String VISIBLE_ASSIGNMENT_PREDICATE = """
            where assignment.tenant_id = :tenantId
                  and (cast(:assignmentId as varchar) is null or assignment.id = cast(:assignmentId as varchar))
                  and (assignment.quiz_id = :quizId
                       or exists (select 1 from assignment_resources resource
                                  where resource.tenant_id = assignment.tenant_id
                                    and resource.assignment_id = assignment.id and resource.quiz_id = :quizId))
            """ + VISIBLE_TO_LEARNER;

    static final String VISIBLE_QUIZ_FOR_LEARNER_SQL = "select exists (select 1 from lms_assignments assignment " + VISIBLE_ASSIGNMENT_PREDICATE + ")";

    /** The assignments {@link #VISIBLE_QUIZ_FOR_LEARNER_SQL} accepts, for the offline import of a result file (same params). */
    static final String VISIBLE_ASSIGNMENT_IDS_SQL = "select assignment.id from lms_assignments assignment " + VISIBLE_ASSIGNMENT_PREDICATE;

    private AssignmentRecipientScope() {
    }
}
