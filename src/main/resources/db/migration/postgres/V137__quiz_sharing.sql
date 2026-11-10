-- Who can see a quiz in the bank and the assign picker, apart from its lifecycle (a teacher's quiz is published
-- so it can be assigned, yet stays theirs until an admin approves it for everyone).
--   PRIVATE  only the owner sees it
--   PENDING  the owner proposed it; admins review it
--   SHARED   everyone in the tenant (every quiz that existed before this migration)
--   REJECTED back with the owner, with sharing_note
ALTER TABLE lms_quizzes ADD COLUMN IF NOT EXISTS sharing VARCHAR(16) NOT NULL DEFAULT 'SHARED';
ALTER TABLE lms_quizzes ADD COLUMN IF NOT EXISTS sharing_note TEXT;
ALTER TABLE lms_quizzes DROP CONSTRAINT IF EXISTS lms_quizzes_sharing_check;
ALTER TABLE lms_quizzes ADD CONSTRAINT lms_quizzes_sharing_check
    CHECK (sharing IN ('PRIVATE', 'PENDING', 'SHARED', 'REJECTED'));
CREATE INDEX IF NOT EXISTS idx_lms_quizzes_tenant_sharing ON lms_quizzes (tenant_id, sharing) WHERE deleted_at IS NULL;
