-- The teacher now picks the assignment kind when assigning (02/12/2026): "training" (unlimited redo, the
-- counted score is the best hand-in) or "testing" (exactly one attempt). Existing assignments keep the
-- behaviour they had, which came from the quiz kind (test/testing -> testing, anything else -> training).
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

ALTER TABLE lms_assignments ADD COLUMN IF NOT EXISTS kind varchar(16) NOT NULL DEFAULT 'training';

UPDATE lms_assignments a
SET kind = 'testing'
FROM lms_quizzes q
WHERE q.id = a.quiz_id
  AND q.tenant_id = a.tenant_id
  AND lower(trim(q.kind)) IN ('test', 'testing');

ALTER TABLE lms_assignments ADD CONSTRAINT ck_lms_assignments_kind CHECK (kind IN ('training', 'testing'));
