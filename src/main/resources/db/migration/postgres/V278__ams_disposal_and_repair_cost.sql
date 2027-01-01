-- AMS: when an asset left the books (lost, retired or sold), so depreciation stops there; what a repair cost and how
-- it was fixed; and the school an incident happened at (the asset may move afterwards).
ALTER TABLE ams_assets ADD COLUMN IF NOT EXISTS disposed_on date;

ALTER TABLE ams_incidents ADD COLUMN IF NOT EXISTS school_id varchar(255);
ALTER TABLE ams_incidents ADD COLUMN IF NOT EXISTS repair_cost bigint CHECK (repair_cost >= 0);
ALTER TABLE ams_incidents ADD COLUMN IF NOT EXISTS resolution varchar(1000);

-- Both tables force row level security; the backfill runs for every tenant.
SELECT set_config('app.maintenance_mode', 'true', true);

UPDATE ams_assets
   SET disposed_on = (updated_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
 WHERE disposed_on IS NULL AND (status IN ('lost', 'retired') OR ownership = 'sold');

UPDATE ams_incidents i
   SET school_id = a.school_id
  FROM ams_assets a
 WHERE a.id = i.asset_id AND i.school_id IS NULL AND a.school_id IS NOT NULL;

SELECT set_config('app.maintenance_mode', 'false', true);
