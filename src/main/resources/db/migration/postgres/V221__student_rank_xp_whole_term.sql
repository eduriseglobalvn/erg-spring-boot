-- Owner, 08/12/2026: XP counts every hand-in of the term (from 01/09/2026), only added before 07/12 (no MISSED, LATE or RUSHED
-- before then). The ledger is append-only and folded in time order, so the earlier hand-ins cannot be appended after the current
-- rows: drop the ledger and let StudentRankJob's new replay marker "xp-v3" rebuild it with the same stable ids.
-- student_frame (unlocked frames, kept for good) and the manual frame choices stay: a chosen frame is always an unlocked one.
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

DELETE FROM student_rank_move;
DELETE FROM student_rank_lp_change;
DELETE FROM student_rank;
DELETE FROM student_rank_replay;
