-- A teacher may share a quiz they own with every teacher of the tenant; null keeps it private.
ALTER TABLE lms_quizzes ADD COLUMN IF NOT EXISTS shared_at timestamptz;
