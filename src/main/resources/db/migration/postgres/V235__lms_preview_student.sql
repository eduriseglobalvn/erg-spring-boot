-- "Học sinh thử": one hidden student per class that teachers sign in as to see the real student portal.
-- Rows with preview = true are excluded from rosters, class size, submission counts, rank and reports.
ALTER TABLE lms_students ADD COLUMN IF NOT EXISTS preview boolean NOT NULL DEFAULT false;

-- One live test student per class: a double click cannot create two.
CREATE UNIQUE INDEX IF NOT EXISTS uq_lms_students_preview_class
    ON lms_students (tenant_id, academic_class_id) WHERE preview AND status <> 'ARCHIVED';
