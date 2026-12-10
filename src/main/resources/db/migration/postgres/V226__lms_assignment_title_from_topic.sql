-- Assignment titles now come from the topic of the assigned quiz (owner rule 10/12/2026): the teacher no longer
-- types a title, re-assigning the same topic to the same target is numbered "<topic> (2)", "(3)", ...
-- This renames the assignments students still see and can still do, so their list matches the new rule:
--   * status assigned/active/published (the visible states) and due_at in the future or not set;
--   * the quiz has a topic (lms_quizzes.category_id -> curriculum_topics) with a non-blank name;
--     assignments without a topic keep their title.
-- Per tenant + class + recipient target (whole class, or the same set of picked students) + topic, ordered by
-- created_at, id: a single assignment gets the plain topic name, several get "<topic> (1)".."(n)".
-- Closed, archived and draft assignments are untouched. Re-running changes nothing (only differing titles are written).
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

WITH candidates AS (
    SELECT a.id,
           a.title,
           left(trim(t.name), 480) AS topic,
           count(*) OVER target AS total,
           row_number() OVER (target ORDER BY a.created_at, a.id) AS position
    FROM lms_assignments a
    JOIN lms_quizzes q ON q.tenant_id = a.tenant_id AND q.id = a.quiz_id
    JOIN curriculum_topics t ON t.tenant_id = q.tenant_id AND t.id = q.category_id
    WHERE nullif(trim(t.name), '') IS NOT NULL
      AND lower(trim(a.status)) IN ('assigned', 'active', 'published')
      AND (a.due_at IS NULL OR a.due_at > now())
    WINDOW target AS (
        PARTITION BY a.tenant_id,
                     a.academic_class_id,
                     coalesce(nullif(lower(trim(a.recipient_mode)), ''), 'class'),
                     CASE
                         WHEN coalesce(nullif(lower(trim(a.recipient_mode)), ''), 'class') = 'class' THEN NULL
                         WHEN jsonb_typeof(a.student_ids) = 'array' THEN
                             (SELECT string_agg(s, ',' ORDER BY s) FROM jsonb_array_elements_text(a.student_ids) s)
                     END,
                     left(trim(t.name), 480)
    )
),
renamed AS (
    SELECT id, CASE WHEN total = 1 THEN topic ELSE topic || ' (' || position || ')' END AS new_title
    FROM candidates
)
UPDATE lms_assignments a
SET title = r.new_title,
    updated_at = now(),
    record_version = coalesce(a.record_version, 0) + 1
FROM renamed r
WHERE a.id = r.id
  AND a.title IS DISTINCT FROM r.new_title;
