-- A period may cover more than one curriculum lesson: actual_period stays the first lesson (so rows written before this
-- column read unchanged), extra_periods holds the further KCT periods as a comma list, e.g. '11,12'.
ALTER TABLE lms_lesson_log_entries ADD COLUMN extra_periods VARCHAR(100);
