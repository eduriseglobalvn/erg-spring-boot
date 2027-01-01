-- AMS: when an asset left the books (lost, retired or sold), so depreciation stops there; what a repair cost and how
-- it was fixed; and the school an incident happened at (the asset may move afterwards).
ALTER TABLE ams_assets ADD COLUMN IF NOT EXISTS disposed_on date;

-- The staff account behind a holder's or a borrower's name, when it was picked from the accounts.
ALTER TABLE ams_assets ADD COLUMN IF NOT EXISTS owner_user_id varchar(255);
ALTER TABLE ams_movements ADD COLUMN IF NOT EXISTS to_user_id varchar(255);

ALTER TABLE ams_incidents ADD COLUMN IF NOT EXISTS school_id varchar(255);
ALTER TABLE ams_incidents ADD COLUMN IF NOT EXISTS repair_cost bigint CHECK (repair_cost >= 0);
ALTER TABLE ams_incidents ADD COLUMN IF NOT EXISTS resolution varchar(1000);

-- Both tables force row level security; the backfill runs for every tenant.
SELECT set_config('app.maintenance_mode', 'true', true);

-- The day the asset left the books: the last edit that changed its status or ownership, as the history recorded it
-- ("Cập nhật: status, ..." / "Sửa hàng loạt: ownership"). Without such a line, the last change of the row.
UPDATE ams_assets a
   SET disposed_on = (COALESCE(
           (SELECT max(e.at) FROM ams_asset_events e
             WHERE e.asset_id = a.id AND e.kind = 'edited' AND (e.title LIKE '%status%' OR e.title LIKE '%ownership%')),
           a.updated_at) AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
 WHERE a.disposed_on IS NULL AND (a.status IN ('lost', 'retired') OR a.ownership = 'sold');

-- The school the machine stood at when the incident was reported, read from the signed slips:
--   * the last slip signed before the report says where it went (a recall or a loan: no school);
--   * with no slip before it, a later recall names the school it was taken from;
--   * with no signed slip at all, the machine never moved, so it is where it is now.
-- Anything else stays empty; the API then answers with the machine's present school.
UPDATE ams_incidents i
   SET school_id = s.school_id
  FROM (
        SELECT i2.id,
               CASE
                   WHEN prior.kind IS NOT NULL THEN CASE WHEN prior.kind IN ('handover', 'transfer') THEN prior.school_id END
                   WHEN later.kind IS NULL THEN a.school_id
                   WHEN later.kind = 'recall' THEN later.school_id
               END AS school_id
          FROM ams_incidents i2
          JOIN ams_assets a ON a.id = i2.asset_id
          LEFT JOIN LATERAL (
                SELECT m.kind, m.school_id
                  FROM ams_movement_items mi
                  JOIN ams_movements m ON m.id = mi.movement_id
                 WHERE mi.asset_id = i2.asset_id AND m.status = 'signed' AND m.signed_at <= i2.reported_at
                 ORDER BY m.signed_at DESC
                 LIMIT 1) prior ON true
          LEFT JOIN LATERAL (
                SELECT m.kind, m.school_id
                  FROM ams_movement_items mi
                  JOIN ams_movements m ON m.id = mi.movement_id
                 WHERE mi.asset_id = i2.asset_id AND m.status = 'signed' AND m.signed_at > i2.reported_at
                 ORDER BY m.signed_at ASC
                 LIMIT 1) later ON true
       ) s
 WHERE s.id = i.id AND i.school_id IS NULL AND s.school_id IS NOT NULL;

SELECT set_config('app.maintenance_mode', 'false', true);
