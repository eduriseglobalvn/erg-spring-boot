-- BUG-033: an attempt on group/students homework was stamped with the assignment's class (the first student's class), so
-- a student from another class counted there. New attempts take the learner's own class (LmsAttemptUseCase.attemptClass);
-- this moves the existing ones to the class the student received the assignment in.
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

UPDATE lms_attempts t
SET class_id = r.class_id
FROM lms_assignments a, assignment_recipients r
WHERE a.tenant_id = t.tenant_id
  AND a.id = t.assignment_id
  AND lower(trim(coalesce(a.recipient_mode, 'class'))) <> 'class'
  AND r.tenant_id = t.tenant_id
  AND r.assignment_id = t.assignment_id
  AND r.student_id = t.student_id
  AND r.class_id IS NOT NULL
  AND t.class_id IS DISTINCT FROM r.class_id;
