-- erg-system issue 584: remind a missing IN 60 minutes after the shift starts (9:00) and a missing OUT 120 minutes
-- after it ends (19:00, Saturday 14:00). Replaces the 30 / 90 of V257, which no job has used yet.
ALTER TABLE tk_policies
    ALTER COLUMN in_remind_after_start_min SET DEFAULT 60,
    ALTER COLUMN out_remind_after_end_min SET DEFAULT 120;

-- The table is FORCE RLS; the update acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

-- only values still at the old default: one set by hand is kept
UPDATE tk_policies SET in_remind_after_start_min = 60 WHERE in_remind_after_start_min = 30;
UPDATE tk_policies SET out_remind_after_end_min = 120 WHERE out_remind_after_end_min = 90;
