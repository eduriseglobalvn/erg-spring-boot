-- Owner's rule of 29/12/2026: a missing punch can be explained for up to one month after the day (it was 3 days).
ALTER TABLE tk_policies ALTER COLUMN explanation_window_days SET DEFAULT 31;

-- The table is FORCE RLS; the update acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

-- Every version of the policy, the past ones too: a day is judged by the version in force on that day.
UPDATE tk_policies SET explanation_window_days = 31 WHERE explanation_window_days < 31;
