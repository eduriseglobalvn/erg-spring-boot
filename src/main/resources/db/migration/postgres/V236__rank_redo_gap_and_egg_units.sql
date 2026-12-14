-- Owner, 14/12/2026 (BUG-105, BUG-106, BUG-096). Rank: a redo earns 90% of the gap above the XP the assignment already earned, so
-- a redo never passes a perfect first try; self-study counts again on each Vietnam day. Egg: units (a good first hand-in +1, a day
-- with any hand-in +5, a streak at a multiple of 3 +5, hatch at 50). Drop the rank ledger and let StudentRankJob's new replay marker
-- "xp-v6" rebuild it from the LMS attempts with stable ids; student_rank_replay stays, so the wallet marker (wallet-v1) is kept and
-- the coin ledger is not replayed. Unhatched eggs that never lost a PET restart from an empty PET ledger so the replay refills
-- them in units; hatched PETs, chosen species and eggs after a leaving keep their rows. student_frame stays, as in V227.
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

DELETE FROM student_rank_move;
DELETE FROM student_rank_lp_change;
DELETE FROM student_rank;

DELETE FROM student_pet_ledger l
USING student_pet p
WHERE p.tenant_id = l.tenant_id AND p.student_id = l.student_id AND p.hatched_at IS NULL AND p.left_at IS NULL;

UPDATE student_pet
SET warmth = 0, seeds = 0, streak = 0, streak_day = NULL, sad = false, fullness = 100, hunger_day = NULL, hungry_days = 0,
    updated_at = now()
WHERE hatched_at IS NULL AND left_at IS NULL;
