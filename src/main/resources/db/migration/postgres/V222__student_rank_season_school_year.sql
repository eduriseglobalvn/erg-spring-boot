-- Owner, 08/12/2026: a rank season is the whole school year (1 Sep - 31 Aug, key "2026-2027"), no reset at HK2. The rows of
-- season "2026-2027-HK1" would linger under the old key: drop the ledger and let StudentRankJob's new replay marker "xp-v4"
-- rebuild it under the new key. student_frame (unlocked frames) and the manual frame choices stay, as in V221.
-- Every table here is FORCE RLS; the migration acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

DELETE FROM student_rank_move;
DELETE FROM student_rank_lp_change;
DELETE FROM student_rank;
DELETE FROM student_rank_replay;
