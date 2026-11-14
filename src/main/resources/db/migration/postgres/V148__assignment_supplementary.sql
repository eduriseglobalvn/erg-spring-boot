-- Supplementary (extra) assignment: out of the main average and overdue lists, XP capped per week.
ALTER TABLE lms_assignments ADD COLUMN IF NOT EXISTS supplementary boolean NOT NULL DEFAULT false;
