-- Student rank v2 (owner's spec 07/12/2026): XP is the only currency, no placement, everyone starts at go IV with 0 XP, and
-- the next tier needs a promotion series. The LP ledger of the old rules is dropped; StudentRankJob's replay marker "xp-v2"
-- rebuilds every ledger from 2026-12-07 with stable ids. student_frame (unlocked frames) stays; the manual frame choices go,
-- so everyone shows the frame of the tier they restart at.
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

DELETE FROM student_rank_move;
DELETE FROM student_rank_lp_change;
DELETE FROM student_rank;
DELETE FROM student_rank_replay;
DELETE FROM student_frame_choice;

-- placement_remaining / placement_sum are no longer read or written but stay for now: the previous app version still
-- selects them while a deploy is switching over. Drop them in a later release.
-- in_series: at 100 XP in division I; the next first hand-ins are the series games (2 wins of 3 promote).
ALTER TABLE student_rank ADD COLUMN IF NOT EXISTS in_series boolean NOT NULL DEFAULT false;
ALTER TABLE student_rank ADD COLUMN IF NOT EXISTS series_wins smallint NOT NULL DEFAULT 0;
ALTER TABLE student_rank ADD COLUMN IF NOT EXISTS series_losses smallint NOT NULL DEFAULT 0;
