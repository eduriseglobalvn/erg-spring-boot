-- Owner, 10/12/2026: a retry ("làm lại") of a training assignment earns 90% of a new hand-in's XP when it beats the best score so
-- far (every improving retry, so the ledger keys a REDO by its attempt: attempt_id); self-study earns the hand-in formula scaled
-- by correct answers; below Bạch kim (bk) a full division I promotes at once, no series. To bring every stored rank to the new
-- rules, drop the ledger and let StudentRankJob's new replay marker "xp-v5" rebuild it from the LMS attempts with stable ids.
-- student_frame (unlocked frames) and the manual frame choices stay, as in V221/V222.
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

DELETE FROM student_rank_move;
DELETE FROM student_rank_lp_change;
DELETE FROM student_rank;
DELETE FROM student_rank_replay;

ALTER TABLE student_rank_lp_change ADD COLUMN IF NOT EXISTS attempt_id varchar(36);

DROP INDEX IF EXISTS uq_student_rank_lp_change_fact;
CREATE UNIQUE INDEX IF NOT EXISTS uq_student_rank_lp_change_fact
    ON student_rank_lp_change (tenant_id, student_id, season_key, coalesce(assignment_id, ''), kind, coalesce(attempt_id, ''));
