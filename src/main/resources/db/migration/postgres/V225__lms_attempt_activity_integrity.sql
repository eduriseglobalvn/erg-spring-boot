-- Anti-cheat counters the player reports on hand-in (focus lost, blocked paste, synthetic clicks, too-fast answers,
-- uniform clicking), so the teacher's progress view can flag them. Null until the student submits.
ALTER TABLE lms_attempt_activity ADD COLUMN IF NOT EXISTS integrity jsonb;
