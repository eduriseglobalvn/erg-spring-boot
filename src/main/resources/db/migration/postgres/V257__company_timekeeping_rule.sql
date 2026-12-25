-- Issue 303: one company-wide timekeeping rule. A company row is a tk_shifts / tk_policies row with school_id NULL
-- (the convention of tk_holidays). Existing school rows stay as they are and still rebuild the days before this one.
ALTER TABLE tk_shifts ALTER COLUMN school_id DROP NOT NULL;
ALTER TABLE tk_policies ALTER COLUMN school_id DROP NOT NULL;

ALTER TABLE tk_policies DROP CONSTRAINT IF EXISTS uq_tk_policies_school_effective;
CREATE UNIQUE INDEX IF NOT EXISTS uq_tk_policies_scope_effective
    ON tk_policies(tenant_id, coalesce(school_id, ''), effective_from);

-- out_closes_at_min counts from midnight because a time column cannot say 24:00.
ALTER TABLE tk_policies
    ADD COLUMN IF NOT EXISTS in_opens_before_min integer NOT NULL DEFAULT 120
        CHECK (in_opens_before_min BETWEEN 0 AND 720),
    ADD COLUMN IF NOT EXISTS out_closes_at_min integer NOT NULL DEFAULT 1440
        CHECK (out_closes_at_min BETWEEN 1 AND 1440),
    ADD COLUMN IF NOT EXISTS in_remind_after_start_min integer NOT NULL DEFAULT 30
        CHECK (in_remind_after_start_min BETWEEN 0 AND 720),
    ADD COLUMN IF NOT EXISTS out_remind_after_end_min integer NOT NULL DEFAULT 90
        CHECK (out_remind_after_end_min BETWEEN 0 AND 720);
ALTER TABLE tk_policies ALTER COLUMN lock_day_of_month SET DEFAULT 1;

-- the row that superseded this one: hidden from the company settings, still read for its past days
ALTER TABLE tk_shifts ADD COLUMN IF NOT EXISTS replaced_by varchar(36);

-- a missing punch on a 0.5 shift is 0.25
ALTER TABLE tk_days ALTER COLUMN work_units TYPE numeric(4,2);

-- The tables are FORCE RLS; the seed acts on all tenants (transaction-local).
SELECT set_config('app.maintenance_mode', 'true', true);

INSERT INTO tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays)
SELECT gen_random_uuid()::text, t.tenant_id, NULL, s.name, s.start_time, s.end_time, s.work_units, s.weekdays
FROM (SELECT DISTINCT tenant_id FROM education_units) t
CROSS JOIN (VALUES
    ('Ca hành chính', time '08:00', time '17:00', 1.0, ARRAY[1,2,3,4,5]),
    ('Ca thứ 7', time '08:00', time '12:00', 0.5, ARRAY[6])
) AS s(name, start_time, end_time, work_units, weekdays)
WHERE NOT EXISTS (SELECT 1 FROM tk_shifts x WHERE x.tenant_id = t.tenant_id AND x.school_id IS NULL);

INSERT INTO tk_policies (id, tenant_id, school_id, effective_from, require_face, approval_chains)
SELECT gen_random_uuid()::text, t.tenant_id, NULL, (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date, false, '{}'::jsonb
FROM (SELECT DISTINCT tenant_id FROM education_units) t
WHERE NOT EXISTS (SELECT 1 FROM tk_policies x WHERE x.tenant_id = t.tenant_id AND x.school_id IS NULL);
