-- PET warmth scale (owner 08/12/2026): the egg now hatches at 30 degrees (PetEngine.HATCH). Eggs still warming keep their
-- progress on the new scale: the old 0..100 warmth divided by 10, rounded up (10 -> 1, 15 -> 2, 20 -> 2). Hatched PETs
-- get the new full warmth. The ledger stays final: its old warmth_delta rows keep the old scale.
SELECT set_config('app.maintenance_mode', 'true', true);

UPDATE student_pet SET warmth = CASE WHEN hatched_at IS NULL THEN LEAST(29, CEIL(warmth / 10.0)) ELSE 30 END, updated_at = now();
